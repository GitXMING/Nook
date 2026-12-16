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
    private readonly Func<string> readName;
    private string? publishedName;
    private string? greetingName;
    private byte[]? greeting;
    private long sequence;
    private TaskCompletionSource audienceChanged = new(TaskCreationOptions.RunContinuationsAsynchronously);
    private static readonly byte[] Revoked = JsonSerializer.SerializeToUtf8Bytes(new Message("revoked"), Protocol.Default.Message);
    private readonly Lock gate = new();
    private readonly HashSet<Peer> peers = [];
    private volatile bool usbEnabled = true;

    public string HostId => identity.HostId;
    public bool UsbEnabled => usbEnabled;

    public (DisplayStatus[] Displays, PairingRequest[] Pending) Connections()
    {
        lock (gate)
        {
            var active = peers.Where(p => p.Active).ToLookup(p => p.DisplayId);
            var displays = identity.Grants.Select(grant =>
            {
                var channels = active[grant.Id];
                int usb = channels.Count(p => p.Usb);
                return new DisplayStatus(grant.Id, grant.Model, grant.Alias, usb, channels.Count() - usb);
            }).ToArray();
            var pending = peers.Select(p => p.Pending?.Request).OfType<PairingRequest>().ToArray();
            return (displays, pending);
        }
    }

    public NookServer(string directory, Func<string> readName)
    {
        identity = new ServerIdentity(directory);
        this.readName = readName;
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
            var (peer, pending) = FindPending(code);
            Activate(peer, identity.Pair(pending.Hash, pending.Request.Model));
            peer.Queue(JsonSerializer.SerializeToUtf8Bytes(new Message("paired"), Protocol.Default.Message));
        }
    });

    public Task RejectAsync(string code)
    {
        lock (gate) Disconnect(FindPending(code).Peer, Error("主机已拒绝配对"));
        return Task.CompletedTask;
    }

    private (Peer Peer, PendingRequest Pending) FindPending(string code)
    {
        foreach (var peer in peers)
            if (peer.Pending is { } pending && pending.Request.Code == code)
                return (peer, pending);
        throw new InvalidOperationException("没有对应的配对请求");
    }

    public Task RenameAsync(string id, string name) => Task.Run(() =>
    {
        lock (gate) identity.Rename(id, name);
    });

    public Task UnpairAsync(string id) => Task.Run(() =>
    {
        lock (gate)
        {
            identity.Unpair(id);
            foreach (var peer in peers.Where(p => p.DisplayId == id).ToArray())
                Disconnect(peer, Revoked);
        }
    });

    public void SetUsbEnabled(bool enabled)
    {
        lock (gate)
        {
            usbEnabled = enabled;
            if (enabled) return;
            foreach (var peer in peers.Where(p => p.Usb).ToArray())
                Disconnect(peer);
        }
    }

    public (bool Online, Task Changed) Audience()
    {
        lock (gate) return (peers.Any(p => p.Active), audienceChanged.Task);
    }

    private void Activate(Peer peer, string id)
    {
        if (!peers.Any(p => p.Active)) SignalAudienceChange();
        peer.Activate(id);
    }

    private void SignalAudienceChange()
    {
        audienceChanged.SetResult();
        audienceChanged = new(TaskCreationOptions.RunContinuationsAsynchronously);
    }

    public void Publish(Task audience, Metrics sample, AiSummary? ai)
    {
        lock (gate)
        {
            // The last channel may have gone away and a new one arrived during sampling.
            if (audience.IsCompleted) return;
            var name = readName();
            bool renamed = name != publishedName;
            publishedName = name;

            byte[]? snapshot = null, update = null;
            sequence++;
            foreach (var peer in peers)
            {
                if (!peer.Active) continue;
                if (!peer.Synchronized || renamed)
                {
                    snapshot ??= JsonSerializer.SerializeToUtf8Bytes(
                        new Snapshot(sequence, name, sample, ai), Protocol.Default.Snapshot);
                    peer.Queue(snapshot);
                    peer.Synchronized = true;
                }
                else
                {
                    update ??= JsonSerializer.SerializeToUtf8Bytes(
                        new SampleUpdate(sequence, sample.At, sample.Cpu, sample.MemoryUsed, sample.MemoryTotal,
                            sample.Down, sample.Up), Protocol.Default.SampleUpdate);
                    peer.Queue(update);
                }
            }
        }
    }

    public void PublishSharing(AiSummary? ai) => Broadcast(() =>
        JsonSerializer.SerializeToUtf8Bytes(new SharingUpdate(++sequence, ai), Protocol.Default.SharingUpdate));

    public void PublishUsage(AiSummary previous, AiSummary current) => Broadcast(() =>
        JsonSerializer.SerializeToUtf8Bytes(current.ChangesSince(previous, ++sequence), Protocol.Default.AiUpdate));

    public void Screen(bool awake) => Broadcast(() =>
        JsonSerializer.SerializeToUtf8Bytes(new Screen(awake), Protocol.Default.Screen));

    private void Broadcast(Func<byte[]> encode)
    {
        lock (gate)
        {
            byte[]? frame = null;
            foreach (var peer in peers)
                if (peer.Synchronized) peer.Queue(frame ??= encode());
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
        byte[] hello;
        lock (gate)
        {
            // An existing reverse port may belong to another process and survive USB pause.
            if (peer.Usb && !usbEnabled) return;
            string name = readName();
            if (greeting == null || name != greetingName)
            {
                greetingName = name;
                greeting = JsonSerializer.SerializeToUtf8Bytes(new Hello(HostId, name), Protocol.Default.Hello);
            }
            hello = greeting;
            peers.Add(peer);
        }
        using var expiry = peer.Deadline.Token.Register(() =>
        {
            lock (gate)
            {
                if (!peer.Active) Disconnect(peer, Error("配对请求已过期"));
            }
        });

        try
        {
            await socket.SendAsync(hello.AsMemory(), WebSocketMessageType.Text, true, lifetime.Token);
            var read = ReceiveAsync(peer, lifetime.Token);
            try
            {
                await peer.SendAsync(lifetime.Token);
            }
            finally
            {
                // Cancelling a pending receive aborts the socket and can discard the final
                // revocation frame. Let the client respond to Close before timing out.
                lifetime.CancelAfter(TimeSpan.FromSeconds(5));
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
        byte[]? final = null;
        try
        {
            var request = await Protocol.ReadRequestAsync(peer.Socket, token);
            if (request == null) return;
            lock (gate)
            {
                if (!peers.Contains(peer)) return;
                var hash = SHA256.HashData(Encoding.UTF8.GetBytes(request.Token));
                var grant = identity.Find(hash);
                if (request.Type == "auth")
                {
                    if (grant == null)
                    {
                        Disconnect(peer, Revoked);
                        return;
                    }
                    identity.UpdateModel(grant, request.Model);
                    Activate(peer, grant.Id);
                }
                else
                {
                    var digest = SHA256.HashData(Encoding.UTF8.GetBytes(HostId + request.Token));
                    string code = Convert.ToHexStringLower(digest.AsSpan(0, 4));
                    if (grant != null || peers.Any(p => p.Pending?.Request.Code == code))
                        throw new InvalidDataException("重复的配对请求");
                    peer.Pending = new PendingRequest(new PairingRequest(code, request.Model), hash);
                    peer.Deadline.CancelAfter(TimeSpan.FromMinutes(2));
                }
            }

            // Keep receiving to process ping and cancellation while the user compares codes.
            var next = await peer.Socket.ReceiveAsync(new byte[1].AsMemory(), token);
            if (next.MessageType != WebSocketMessageType.Close)
                final = Error("已完成握手，不再接受客户端消息");
        }
        catch (JsonException)
        {
            final = Error("无法解析配对消息");
        }
        catch (InvalidDataException exception)
        {
            final = Error(exception.Message);
        }
        catch (Exception exception) when (exception is IOException or UnauthorizedAccessException)
        {
            final = Error("主机无法更新设备信息");
        }
        finally
        {
            lock (gate) Disconnect(peer, final);
        }
    }

    private static byte[] Error(string reason) =>
        JsonSerializer.SerializeToUtf8Bytes(new Failure(reason), Protocol.Default.Failure);

    private void Disconnect(Peer peer, byte[]? final = null)
    {
        if (!peers.Remove(peer)) return;
        if (peer.Active && !peers.Any(p => p.Active)) SignalAudienceChange();
        peer.Complete(final);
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

    private sealed record PendingRequest(PairingRequest Request, byte[] Hash);

    private sealed class Peer(WebSocket socket, bool usb) : IDisposable
    {
        // One writer per socket. A blocked client must not accumulate snapshots or stall others.
        // Allow paired + snapshot + scope reset + query result + a live display event.
        private readonly Channel<byte[]> messages = Channel.CreateBounded<byte[]>(5);
        private volatile byte[]? final;
        public WebSocket Socket => socket;
        public bool Usb => usb;
        public string? DisplayId { get; private set; }
        public bool Active => DisplayId != null;
        public bool Synchronized { get; set; }
        public PendingRequest? Pending { get; set; }
        public CancellationTokenSource Deadline { get; } = new(TimeSpan.FromMinutes(3));

        public void Activate(string displayId)
        {
            Deadline.CancelAfter(Timeout.Infinite);
            Pending = null;
            DisplayId = displayId;
        }

        public void Queue(byte[] message)
        {
            if (!messages.Writer.TryWrite(message)) socket.Abort();
        }

        public void Complete(byte[]? lastFrame)
        {
            final = lastFrame;
            messages.Writer.TryComplete();
        }

        public async Task SendAsync(CancellationToken token)
        {
            await foreach (var frame in messages.Reader.ReadAllAsync(token))
            {
                if (final != null) break;
                await socket.SendAsync(frame.AsMemory(), WebSocketMessageType.Text, true, token);
            }
            if (final != null)
                await socket.SendAsync(final.AsMemory(), WebSocketMessageType.Text, true, token);
            await socket.CloseOutputAsync(WebSocketCloseStatus.NormalClosure, null, token);
        }

        public void Dispose() => Deadline.Dispose();
    }
}
