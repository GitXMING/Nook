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
    private NetworkInterface[]? macAdapters;
    private int networkChanged;
    private long enumeratedAt;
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
    }

    public string Name => probe.Name;
    public bool CanWatchDisplay => lastAwake.HasValue;
    public event Action<bool>? ScreenChanged;

    public void NetworkChanged() => Interlocked.Exchange(ref networkChanged, 1);

    public void Reset()
    {
        lastAwake = null;
        lastSampleTime = 0;
        macAdapters = null;
    }

    public Metrics Sample(bool online)
    {
        var awake = online ? probe.DisplayAwake : null;
        var previousAwake = lastAwake;
        lastAwake = awake;
        if (awake.HasValue && previousAwake.HasValue && awake != previousAwake)
            ScreenChanged?.Invoke(awake.Value);

        var counters = probe.ReadCounters();
        if (online) ReadNetwork();
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var timestamp = Stopwatch.GetTimestamp();
        // Sleep can suspend the monotonic clock. The wire protocol expires a source after 5s.
        var elapsed = Stopwatch.GetElapsedTime(lastTimestamp, timestamp).TotalSeconds;
        double? cpu = null;
        long? down = null, up = null;
        if (now > lastSampleTime && now - lastSampleTime <= (online ? 5_000 : 10_000) && elapsed > 0)
        {
            if (counters.Busy >= last.Busy && counters.Idle >= last.Idle)
            {
                var busy = counters.Busy - last.Busy;
                var total = busy + (counters.Idle - last.Idle);
                if (total > 0) cpu = 100d * busy / total;
            }
            if (online) (down, up) = Rates(elapsed);
        }

        last = counters;
        lastSampleTime = now;
        lastTimestamp = timestamp;
        if (online) (previous, current) = (current, previous);
        return new Metrics(now, cpu, counters.UsedBytes, counters.TotalBytes, down, up);
    }

    private void ReadNetwork()
    {
        current.Clear();
        // On macOS enumeration resolves properties for every interface. Only reuse
        // the interface list: GetIPStatistics reads fresh counters by name each time.
        // Link state can change without an IP address notification.
        var adapters = macAdapters;
        macAdapters = null;
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        if (Interlocked.Exchange(ref networkChanged, 0) != 0 || adapters == null ||
            now - enumeratedAt is < 0 or >= 5_000)
        {
            adapters = NetworkInterface.GetAllNetworkInterfaces();
            enumeratedAt = now;
        }
        foreach (var adapter in adapters)
        {
            if (!IsTrafficSource(adapter)) continue;
            var stats = adapter.GetIPStatistics();
            current.Add(adapter.Id, new Bytes(stats.BytesReceived, stats.BytesSent));
        }
        if (OperatingSystem.IsMacOS()) macAdapters = adapters;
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
