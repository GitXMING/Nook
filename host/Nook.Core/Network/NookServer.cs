using System.Diagnostics;
using System.Net;
using System.Net.WebSockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Threading.Channels;
using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Server.Kestrel.Core;
using Microsoft.Extensions.Logging;

namespace Nook.Core;

internal sealed class NookServer : IAsyncDisposable
{
    private readonly ServerIdentity identity;
    private readonly WebApplication app;
    private readonly byte[] greeting;
    private readonly Lock gate = new();
    private readonly HashSet<Peer> peers = [];

    public string HostId => identity.HostId;
    public bool Paired { get { lock (gate) return identity.Paired; } }
    public int ConnectionCount { get { lock (gate) return peers.Count(p => p.Active); } }
    public bool UsbConnected { get { lock (gate) return peers.Any(p => p.Active && p.Usb); } }
    public IReadOnlyList<string> PendingCodes
    {
        get
        {
            lock (gate) return peers.Select(p => p.Pending?.Code).OfType<string>().ToArray();
        }
    }

    public NookServer(string directory, string name, bool isMini)
    {
        identity = new ServerIdentity(directory);
        string kind = isMini ? "mini" : OperatingSystem.IsMacOS() ? "mac" : "host";
        var hello = new Hello(HostId, name, kind);
        greeting = JsonSerializer.SerializeToUtf8Bytes(hello, Protocol.Default.Hello);
        var builder = WebApplication.CreateSlimBuilder(new WebApplicationOptions
        {
            // The default configuration watcher must never scan the application bundle
            // on an external volume. Nook's private data directory is already local.
            ContentRootPath = directory
        });
        // This is an embedded service. Only the explicitly configured TLS endpoint is allowed.
        builder.Configuration.Sources.Clear();
        builder.Logging.ClearProviders();
        builder.WebHost.UseKestrelHttpsConfiguration().ConfigureKestrel(options =>
        {
            options.ListenAnyIP(Agent.Port, endpoint =>
            {
                endpoint.Protocols = HttpProtocols.Http1;
                endpoint.UseHttps(identity.Certificate);
            });
        });
        app = builder.Build();
        app.UseWebSockets();
        app.Run(ServeAsync);
    }

    public Task StartAsync(CancellationToken token) => app.StartAsync(token);

    public Task ApproveAsync(string code) => Task.Run(() =>
    {
        lock (gate)
        {
            var (peer, hash) = FindPending(code);
            identity.Pair(hash);
            DisconnectTablet("已改为配对另一台平板");
            peer.Activate();
            peer.Queue(JsonSerializer.SerializeToUtf8Bytes(new Message("paired"), Protocol.Default.Message));
        }
    });

    public Task RejectAsync(string code)
    {
        lock (gate) Disconnect(FindPending(code).Peer, "主机已拒绝配对");
        return Task.CompletedTask;
    }

    private (Peer Peer, byte[] Hash) FindPending(string code)
    {
        foreach (var peer in peers)
            if (peer.Pending is { } request && request.Code == code)
                return (peer, request.Hash);
        throw new InvalidOperationException("没有对应的配对请求");
    }

    public Task UnpairAsync() => Task.Run(() =>
    {
        lock (gate)
        {
            identity.Unpair();
            DisconnectTablet("主机已取消配对");
        }
    });

    public Task CloseUsbAsync()
    {
        lock (gate)
        {
            foreach (var peer in peers.Where(p => p.Usb).ToArray())
                Disconnect(peer);
        }
        return Task.CompletedTask;
    }

    public void Publish(Metrics sample, Codex? codex)
    {
        var frame = new Snapshot(sample.At, sample.Cpu, sample.MemoryUsed, sample.MemoryTotal,
            sample.Down, sample.Up, codex);
        Broadcast(JsonSerializer.SerializeToUtf8Bytes(frame, Protocol.Default.Snapshot));
    }

    public void Screen(bool awake) =>
        Broadcast(JsonSerializer.SerializeToUtf8Bytes(new Screen(awake), Protocol.Default.Screen));

    private void Broadcast(byte[] frame)
    {
        lock (gate)
        {
            foreach (var peer in peers)
                if (peer.Active) peer.Queue(frame);
        }
    }

    private async Task ServeAsync(HttpContext context)
    {
        if (context.Request.Path != "/" || !context.WebSockets.IsWebSocketRequest)
        {
            context.Response.StatusCode = StatusCodes.Status404NotFound;
            return;
        }

        using var socket = await context.WebSockets.AcceptWebSocketAsync();
        using var lifetime = CancellationTokenSource.CreateLinkedTokenSource(
            context.RequestAborted, app.Lifetime.ApplicationStopping);
        var address = context.Connection.RemoteIpAddress;
        using var peer = new Peer(socket, address != null && IPAddress.IsLoopback(address));
        lock (gate) peers.Add(peer);
        using var expiry = peer.Deadline.Token.Register(() =>
        {
            lock (gate)
            {
                if (!peer.Active) Disconnect(peer, "配对请求已过期");
            }
        });

        try
        {
            await socket.SendAsync(greeting.AsMemory(), WebSocketMessageType.Text, true, lifetime.Token);
            var read = ReceiveAsync(peer, lifetime.Token);
            try
            {
                await peer.SendAsync(lifetime.Token);
            }
            finally
            {
                lifetime.Cancel();
                await read;
            }
        }
        catch (OperationCanceledException) when (lifetime.IsCancellationRequested)
        {
            // The connection or the host stopped.
        }
        catch (WebSocketException error)
        {
            Trace.TraceInformation("Nook WebSocket disconnected: {0}", error.WebSocketErrorCode);
        }
        finally
        {
            lock (gate) Disconnect(peer);
        }
    }

    private async Task ReceiveAsync(Peer peer, CancellationToken token)
    {
        string? error = null;
        try
        {
            var request = await Protocol.ReadRequestAsync(peer.Socket, token);
            if (request == null) return;
            lock (gate)
            {
                if (!peers.Contains(peer)) return;
                var hash = SHA256.HashData(Encoding.UTF8.GetBytes(request.Token));
                if (request.Type == "auth")
                {
                    if (!identity.Accepts(hash))
                        throw new InvalidDataException("请重新配对");
                    peer.Activate();
                }
                else
                {
                    var digest = SHA256.HashData(Encoding.UTF8.GetBytes(HostId + request.Token));
                    string code = Convert.ToHexStringLower(digest.AsSpan(0, 4));
                    if (peers.Any(p => p.Pending?.Code == code))
                        throw new InvalidDataException("重复的配对请求");
                    peer.Pending = new PendingRequest(code, hash);
                    peer.Deadline.CancelAfter(TimeSpan.FromMinutes(2));
                }
            }

            // Keep receiving to process ping and cancellation while the user compares codes.
            var next = await peer.Socket.ReceiveAsync(new byte[1].AsMemory(), token);
            if (next.MessageType != WebSocketMessageType.Close)
                error = "已完成握手，不再接受客户端消息";
        }
        catch (JsonException)
        {
            error = "无法解析配对消息";
        }
        catch (InvalidDataException exception)
        {
            error = exception.Message;
        }
        finally
        {
            lock (gate) Disconnect(peer, error);
        }
    }

    private void DisconnectTablet(string reason)
    {
        foreach (var peer in peers.Where(p => p.Active).ToArray())
            Disconnect(peer, reason);
    }

    private void Disconnect(Peer peer, string? reason = null)
    {
        if (peers.Remove(peer)) peer.Complete(reason);
    }

    public async ValueTask DisposeAsync()
    {
        try
        {
            await app.StopAsync();
            await app.DisposeAsync();
        }
        finally
        {
            identity.Dispose();
        }
    }

    private sealed record PendingRequest(string Code, byte[] Hash);

    private sealed class Peer(WebSocket socket, bool usb) : IDisposable
    {
        // One writer per socket. A blocked client must not accumulate snapshots or stall others.
        private readonly Channel<byte[]> messages = Channel.CreateBounded<byte[]>(2);
        private volatile string? rejection;
        public WebSocket Socket => socket;
        public bool Usb => usb;
        public bool Active { get; private set; }
        public PendingRequest? Pending { get; set; }
        public CancellationTokenSource Deadline { get; } = new(TimeSpan.FromMinutes(3));

        public void Activate()
        {
            Deadline.CancelAfter(Timeout.Infinite);
            Pending = null;
            Active = true;
        }

        public void Queue(byte[] message)
        {
            if (!messages.Writer.TryWrite(message)) socket.Abort();
        }

        public void Complete(string? reason)
        {
            rejection = reason;
            messages.Writer.TryComplete();
        }

        public async Task SendAsync(CancellationToken token)
        {
            await foreach (var frame in messages.Reader.ReadAllAsync(token))
            {
                if (rejection != null) break;
                await socket.SendAsync(frame.AsMemory(), WebSocketMessageType.Text, true, token);
            }
            if (rejection != null)
            {
                byte[] frame = JsonSerializer.SerializeToUtf8Bytes(new Failure(rejection), Protocol.Default.Failure);
                await socket.SendAsync(frame.AsMemory(), WebSocketMessageType.Text, true, token);
            }
            await socket.CloseOutputAsync(WebSocketCloseStatus.NormalClosure, null, token);
        }

        public void Dispose() => Deadline.Dispose();
    }
}
