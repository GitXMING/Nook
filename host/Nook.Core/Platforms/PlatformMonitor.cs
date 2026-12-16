using System.Diagnostics;
using System.Net.NetworkInformation;

namespace Nook.Core;

internal readonly record struct SystemCounters(ulong Busy, ulong Idle, long UsedBytes, long TotalBytes);

internal interface ISystemProbe : IDisposable
{
    string Name { get; }
    SystemCounters ReadCounters();
    bool? DisplayAwake { get; }
}

// One producer per host. A change of transport must never reset the machine's sampling baseline.
internal sealed class PlatformMonitor : IDisposable
{
    private readonly record struct Bytes(long Received, long Sent);
    private readonly ISystemProbe probe;
    private Dictionary<string, Bytes> previous = [];
    private Dictionary<string, Bytes> current = [];
    private SystemCounters last;
    private long lastTimestamp;
    private long lastSampleTime;
    private bool? lastAwake;

    public PlatformMonitor()
    {
        probe = OperatingSystem.IsMacOS() ? new MacProbe()
            : OperatingSystem.IsLinux() ? new LinuxProbe()
            : OperatingSystem.IsWindows() ? new WindowsProbe()
            : throw new PlatformNotSupportedException("不支持此操作系统的主机指标");
        lastAwake = probe.DisplayAwake;
    }

    public string Name => probe.Name;
    public bool IsMini => OperatingSystem.IsMacOS() && Name == "Mac mini";
    public bool CanWatchDisplay => lastAwake.HasValue;
    public event Action<bool>? ScreenChanged;

    public Metrics Sample()
    {
        var awake = probe.DisplayAwake;
        var previousAwake = lastAwake;
        lastAwake = awake;
        if (awake.HasValue && previousAwake.HasValue && awake != previousAwake)
            ScreenChanged?.Invoke(awake.Value);

        var counters = probe.ReadCounters();
        ReadNetwork();
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var timestamp = Stopwatch.GetTimestamp();
        // Sleep can suspend the monotonic clock. The wire protocol expires a source after 5s.
        var elapsed = Stopwatch.GetElapsedTime(lastTimestamp, timestamp).TotalSeconds;
        double? cpu = null;
        long? down = null, up = null;
        if (now - lastSampleTime is > 0 and <= 5_000 && elapsed > 0)
        {
            if (counters.Busy >= last.Busy && counters.Idle >= last.Idle)
            {
                var busy = counters.Busy - last.Busy;
                var total = busy + (counters.Idle - last.Idle);
                if (total > 0) cpu = 100d * busy / total;
            }
            (down, up) = Rates(elapsed);
        }

        last = counters;
        lastSampleTime = now;
        lastTimestamp = timestamp;
        (previous, current) = (current, previous);
        return new Metrics(now, cpu, counters.UsedBytes, counters.TotalBytes, down, up);
    }

    private void ReadNetwork()
    {
        current.Clear();
        foreach (var adapter in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (!IsTrafficSource(adapter)) continue;
            var stats = adapter.GetIPStatistics();
            current.Add(adapter.Id, new Bytes(stats.BytesReceived, stats.BytesSent));
        }
    }

    private static bool IsTrafficSource(NetworkInterface adapter)
    {
        if (adapter.OperationalStatus != OperationalStatus.Up) return false;
        if (OperatingSystem.IsMacOS()) return adapter.Name.StartsWith("en", StringComparison.Ordinal);
        if (adapter.NetworkInterfaceType is not (NetworkInterfaceType.Ethernet or NetworkInterfaceType.Wireless80211
            or NetworkInterfaceType.GigabitEthernet or NetworkInterfaceType.FastEthernetT or NetworkInterfaceType.FastEthernetFx))
            return false;
        if (!OperatingSystem.IsLinux()) return true;

        // Count a bridge or bond once and include routed virtual NICs on headless guests.
        string path = $"/sys/class/net/{adapter.Name}";
        return !Directory.Exists(path + "/master") &&
            (Directory.Exists(path + "/device") || adapter.GetIPProperties().GatewayAddresses.Count > 0);
    }

    private (long? Down, long? Up) Rates(double seconds)
    {
        if (current.Count == 0 || current.Count != previous.Count) return (null, null);
        long rx = 0, tx = 0;
        foreach (var (id, value) in current)
        {
            if (!previous.TryGetValue(id, out var old) ||
                value.Received < old.Received || value.Sent < old.Sent) return (null, null);
            rx += value.Received - old.Received;
            tx += value.Sent - old.Sent;
        }
        return ((long)(rx / seconds), (long)(tx / seconds));
    }

    public void Dispose() => probe.Dispose();
}
