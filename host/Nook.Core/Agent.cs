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
    private volatile Codex? codex;
    private volatile string discovery = "正在启动局域网发现";
    private volatile string sampleText = "采集中";
    private volatile string usbStatus = "检查 USB 设备";
    private volatile string? error;
    private volatile bool usbEnabled = true;

    private NookServer Server => server ?? throw new InvalidOperationException("主机尚未启动");

    public AgentStatus Status
    {
        get
        {
            var usage = codex;
            string? summary = usage == null ? null :
                $"Magpie · {(usage.Accounts == null ? "额度不可用" : "额度已同步")} · " +
                (usage.Today == null ? "总用量不可用" : $"今日 {usage.Today.TotalTokens:N0} Token");
            var count = server?.ConnectionCount ?? 0;
            string service = server == null ? "正在启动" : count == 0 ? "等待平板连接" : $"平板在线 · {count} 条通道";
            return new(monitor?.Name ?? "Nook", service, discovery, usbStatus, usbEnabled, sampleText,
                summary, server?.Paired == true, server?.PendingCodes ?? [], error);
        }
    }

    public async Task StartAsync(CancellationToken token)
    {
        string root = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData,
            Environment.SpecialFolderOption.Create);
        if (string.IsNullOrEmpty(root)) throw new IOException("找不到本机应用数据目录");
        string directory = Path.Combine(root, "Nook");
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
        server = new NookServer(directory, monitor.Name, monitor.IsMini);
        await server.StartAsync(token).ConfigureAwait(false);
        monitor.ScreenChanged += server.Screen;
        NetworkChange.NetworkAddressChanged += OnNetworkChanged;
        var stopping = lifetime.Token;
        if (monitor.IsMini)
        {
            codex = new(null, null);
            workers.Add(Task.Run(() => UpdateUsageAsync(stopping)));
        }
        workers.Add(Task.Run(() => SampleAsync(monitor, stopping)));
        workers.Add(Task.Run(() => MaintainConnectionsAsync(stopping)));
        workers.Add(Task.Run(() => LocalControl.ListenAsync(this, stopping)));
    }

    // A failed worker must end the service rather than leave a healthy-looking tray icon.
    public Task WaitForShutdownAsync(CancellationToken token) =>
        Task.WhenAny(workers).Unwrap().WaitAsync(token);

    private async Task SampleAsync(PlatformMonitor platform, CancellationToken token)
    {
        using var timer = new PeriodicTimer(TimeSpan.FromSeconds(1));
        do
        {
            try
            {
                var sample = platform.Sample();
                Server.Publish(sample, codex);
                string cpu = sample.Cpu is { } value ? $"{value:F0}%" : "采集中";
                sampleText = $"CPU {cpu} · 内存 {sample.MemoryUsed / 1073741824d:F1} GB" +
                    (platform.CanWatchDisplay ? "" : " · 无屏幕事件");
                error = null;
            }
            catch (Exception ex) when (ex is Win32Exception or IOException or InvalidDataException or NetworkInformationException or SocketException)
            {
                sampleText = "采样暂不可用";
                error = ex.Message;
            }
        } while (await timer.WaitForNextTickAsync(token));
    }

    private async Task UpdateUsageAsync(CancellationToken token)
    {
        using var magpie = new Magpie();
        using var timer = new PeriodicTimer(TimeSpan.FromMinutes(1));
        do
        {
            codex = await magpie.ReadAsync(token);
        } while (await timer.WaitForNextTickAsync(token));
    }

    private void OnNetworkChanged(object? sender, EventArgs e) => Interlocked.Exchange(ref networkChanged, 1);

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
                if (usbEnabled)
                    usbStatus = Server.UsbConnected ? "USB 已连接" : await usb.RefreshAsync(token);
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
            if (enabled)
            {
                usbEnabled = true;
                usbStatus = await usb.RefreshAsync(token);
            }
            else
            {
                await usb.StopAsync();
                await Server.CloseUsbAsync();
                usbEnabled = false;
                usbStatus = "USB 转发已暂停";
            }
        }
        finally
        {
            usbLock.Release();
        }
    }

    public Task ApproveAsync(string code) => Server.ApproveAsync(code);
    public Task RejectAsync(string code) => Server.RejectAsync(code);
    public Task UnpairAsync() => Server.UnpairAsync();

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
            if (server != null) await server.DisposeAsync();
            try { await usb.StopAsync(); }
            catch (IOException ex) { Console.Error.WriteLine(ex.Message); }
            usbLock.Dispose();
            lifetime.Dispose();
            ownership?.Dispose();
        }
    }
}
