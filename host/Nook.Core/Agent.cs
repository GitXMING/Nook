using System.ComponentModel;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using Haukcode.Mdns;

namespace Nook.Core;

public sealed class Agent : IAsyncDisposable
{
    internal const int Port = 48231;
    private readonly CancellationTokenSource lifetime = new();
    private readonly SemaphoreSlim usbLock = new(1, 1);
    private readonly UsbBridge usb = new();
    private FileStream? ownership;
    private PlatformMonitor? monitor;
    private NookServer? server;
    private MdnsAdvertiser? advertiser;
    private int networkChanged = 1;
    private readonly List<Task> workers = [];
    private readonly Lock usageGate = new();
    private readonly SemaphoreSlim sharingChanged = new(0, 1);
    private string? sharingFile;
    private UsageSharing sharing = UsageSharing.Off;
    private AiSummary? usage;
    private string? usageError;
    private volatile string discovery = "正在启动局域网发现";
    private volatile string sampleText = "采集中";
    private volatile string usbStatus = "检查 USB 设备";
    private volatile string? error;

    private NookServer Server => server ?? throw new InvalidOperationException("主机尚未启动");

    public AgentStatus Status
    {
        get
        {
            UsageSharing settings;
            AiSummary? summary;
            string? failure;
            lock (usageGate) (settings, summary, failure) = (sharing, usage, usageError);
            var (displays, pending) = Server.Connections();
            int online = displays.Count(display => display.Channels > 0);
            int channels = displays.Sum(display => display.Channels);
            string service = $"已配对 {displays.Length} 台 · 在线 {online} 台 · {channels} 条通道";
            var name = monitor?.Name ?? throw new InvalidOperationException("主机尚未启动");
            return new(name, service, discovery, usbStatus, Server.UsbEnabled, sampleText,
                summary?.Status() ?? "Magpie · 未共享", failure, settings, displays, pending, error);
        }
    }

    public async Task StartAsync(CancellationToken token)
    {
        string directory = PrivateFile.DirectoryPath;
        if (OperatingSystem.IsWindows()) Directory.CreateDirectory(directory);
        else Directory.CreateDirectory(directory, UnixFileMode.UserRead | UnixFileMode.UserWrite | UnixFileMode.UserExecute);
        try
        {
            ownership = File.Open(Path.Combine(directory, "agent.lock"), FileMode.OpenOrCreate, FileAccess.ReadWrite, FileShare.None);
        }
        catch (IOException ex)
        {
            throw new IOException("无法独占 Nook 数据目录，请检查是否已有主机端在运行。", ex);
        }

        monitor = new PlatformMonitor();
        server = new NookServer(directory, () => monitor.Name);
        sharingFile = Path.Combine(directory, "sharing.json");
        var initial = UsageSharing.Load(sharingFile);
        lock (usageGate) ApplySharing(initial);
        await server.StartAsync(token).ConfigureAwait(false);
        monitor.ScreenChanged += server.Screen;
        NetworkChange.NetworkAddressChanged += OnNetworkChanged;
        var stopping = lifetime.Token;
        workers.Add(Task.Run(() => UpdateUsageAsync(stopping)));
        workers.Add(Task.Run(() => SampleAsync(monitor, stopping)));
        workers.Add(Task.Run(() => MaintainConnectionsAsync(stopping)));
        workers.Add(Task.Run(() => LocalControl.ListenAsync(this, stopping)));
    }

    // A failed worker must end the service rather than leave a healthy-looking tray icon.
    public Task WaitForShutdownAsync(CancellationToken token) =>
        Task.WhenAny(workers).Unwrap().WaitAsync(token);

    private async Task SampleAsync(PlatformMonitor platform, CancellationToken token)
    {
        while (!token.IsCancellationRequested)
        {
            var (online, changed) = Server.Audience();
            platform.Reset();
            using var timer = new PeriodicTimer(TimeSpan.FromSeconds(online ? 1 : 5));
            while (!changed.IsCompleted && !token.IsCancellationRequested)
            {
                try
                {
                    var sample = platform.Sample(online);
                    if (online)
                    {
                        lock (usageGate) Server.Publish(changed, sample, usage);
                    }
                    string cpu = sample.Cpu is { } value ? $"{value:F0}%" : "采集中";
                    string detail = online
                        ? (platform.CanWatchDisplay ? "" : " · 无屏幕事件")
                        : $" · 空闲采样 {DateTimeOffset.FromUnixTimeMilliseconds(sample.At).ToLocalTime():HH:mm:ss}";
                    sampleText = $"CPU {cpu} · 内存 {sample.MemoryUsed / 1073741824d:F1} GB{detail}";
                    error = null;
                }
                catch (Exception ex) when (ex is Win32Exception or IOException or InvalidDataException or NetworkInformationException or SocketException)
                {
                    sampleText = "采样暂不可用";
                    error = ex.Message;
                }
                await Task.WhenAny(changed, timer.WaitForNextTickAsync(token).AsTask());
            }
        }
    }

    public async Task<SubscriptionOption[]> ListAccountsAsync()
    {
        using var magpie = new Magpie(Server.HostId);
        return await magpie.ListAccountsAsync(lifetime.Token).ConfigureAwait(false);
    }

    public async Task SetSharingAsync(UsageSharing value, UsageSharing? expected = null)
    {
        value.Validate();
        UsageSharing current;
        lock (usageGate) current = sharing;
        var added = value.Accounts.Except(current.Accounts).ToArray();
        if (added.Length > 0)
        {
            var accounts = await ListAccountsAsync().ConfigureAwait(false);
            if (added.Except(accounts.Select(a => a.Id)).Any())
                throw new InvalidOperationException("找不到所选订阅，请刷新订阅列表");
        }
        lock (usageGate)
        {
            lifetime.Token.ThrowIfCancellationRequested();
            if (!ReferenceEquals(expected ?? current, sharing))
                throw new InvalidOperationException("共享设置已更改，请重新查看后再保存");
            value.Save(sharingFile ?? throw new InvalidOperationException("主机尚未启动"));
            ApplySharing(value);
            Server.PublishSharing(usage);
            if (sharingChanged.CurrentCount == 0) sharingChanged.Release();
        }
    }

    private void ApplySharing(UsageSharing value)
    {
        sharing = value;
        usageError = null;
        usage = value.Enabled ? new("Magpie", null, value.Total, value.Providers,
            value.Accounts.Length > 0, null, null, null) : null;
    }

    private async Task UpdateUsageAsync(CancellationToken token)
    {
        using var magpie = new Magpie(Server.HostId);
        while (true)
        {
            UsageSharing current;
            lock (usageGate)
            {
                // Coalesce edits made during the previous read into one fresh request.
                sharingChanged.Wait(0);
                current = sharing;
            }
            if (!current.Enabled)
            {
                await sharingChanged.WaitAsync(token);
                continue;
            }
            var result = await magpie.ReadAsync(current, token);
            lock (usageGate)
            {
                if (!ReferenceEquals(current, sharing)) continue;
                Server.PublishUsage(usage ?? throw new InvalidOperationException("共享未启用"), result.Summary);
                (usage, usageError) = result;
            }
            await sharingChanged.WaitAsync(TimeSpan.FromMinutes(1), token);
        }
    }

    private void OnNetworkChanged(object? sender, EventArgs e)
    {
        monitor?.NetworkChanged();
        Interlocked.Exchange(ref networkChanged, 1);
    }

    private async Task MaintainConnectionsAsync(CancellationToken token)
    {
        using var timer = new PeriodicTimer(TimeSpan.FromSeconds(3));
        do
        {
            if (Interlocked.Exchange(ref networkChanged, 0) != 0)
            {
                advertiser?.Dispose();
                try
                {
                    var profile = new ServiceProfile($"Nook-{Server.HostId[..8]}", "_nook._tcp", Port);
                    advertiser = new MdnsAdvertiser(profile);
                    advertiser.Start();
                    discovery = "已启动局域网广播";
                }
                catch (Exception ex) when (ex is SocketException or InvalidOperationException or NetworkInformationException)
                {
                    discovery = "局域网广播不可用 · 检查本地网络权限或网卡";
                    Console.Error.WriteLine(ex.Message);
                }
            }

            await usbLock.WaitAsync(token);
            try
            {
                if (Server.UsbEnabled)
                    usbStatus = await usb.RefreshAsync(token);
            }
            catch (Exception ex) when (ex is IOException or Win32Exception)
            {
                usbStatus = "USB 不可用 · " + ex.Message;
            }
            finally
            {
                usbLock.Release();
            }
        } while (await timer.WaitForNextTickAsync(token));
    }

    public async Task SetUsbEnabledAsync(bool enabled)
    {
        var token = lifetime.Token;
        await usbLock.WaitAsync(token).ConfigureAwait(false);
        try
        {
            Server.SetUsbEnabled(enabled);
            if (enabled)
            {
                usbStatus = await usb.RefreshAsync(token);
            }
            else
            {
                await usb.StopAsync(exiting: false);
                usbStatus = "USB 转发已暂停";
            }
        }
        catch (Exception ex) when (ex is IOException or Win32Exception)
        {
            usbStatus = (enabled ? "USB 不可用 · " : "USB 已暂停，转发清理失败 · ") + ex.Message;
            throw new IOException(usbStatus, ex);
        }
        finally
        {
            usbLock.Release();
        }
    }

    public Task ApproveAsync(string code) => Server.ApproveAsync(code);
    public Task RejectAsync(string code) => Server.RejectAsync(code);
    public Task RenameAsync(string id, string name) => Server.RenameAsync(id, name);
    public Task UnpairAsync(string id) => Server.UnpairAsync(id);

    public async ValueTask DisposeAsync()
    {
        NetworkChange.NetworkAddressChanged -= OnNetworkChanged;
        await lifetime.CancelAsync();
        try
        {
            await Task.WhenAll(workers).ConfigureAwait(false);
        }
        catch (OperationCanceledException) when (lifetime.IsCancellationRequested)
        {
            // Periodic timers and the local pipe were waiting for the next operation.
        }
        finally
        {
            advertiser?.Dispose();
            monitor?.Dispose();
            // A tray action may still be finishing an adb bind outside the worker tasks.
            await usbLock.WaitAsync().ConfigureAwait(false);
            try
            {
                if (server != null) await server.DisposeAsync();
                try { await usb.StopAsync(exiting: true); }
                catch (Exception ex) when (ex is IOException or Win32Exception) { Console.Error.WriteLine(ex.Message); }
            }
            finally
            {
                usbLock.Dispose();
                lock (usageGate)
                {
                    sharingChanged.Dispose();
                    lifetime.Dispose();
                }
                ownership?.Dispose();
            }
        }
    }
}
