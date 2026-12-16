using System.Globalization;
using System.Runtime.InteropServices;

namespace Nook.Core;

internal sealed unsafe partial class LinuxProbe : ISystemProbe
{
    private const string Systemd = "libsystemd.so.0";
    private const string Xcb = "libxcb.so.1";
    private const string Dpms = "libxcb-dpms.so.0";
    private const string Mutter = "org.gnome.Mutter.DisplayConfig";
    private nint bus;
    private nint display;

    public string Name => Environment.MachineName;

    public LinuxProbe()
    {
        // XWayland's virtual display does not describe the physical monitor.
        if (!string.IsNullOrEmpty(Environment.GetEnvironmentVariable("WAYLAND_DISPLAY")))
        {
            var desktop = Environment.GetEnvironmentVariable("XDG_CURRENT_DESKTOP");
            if (desktop?.Contains("GNOME", StringComparison.OrdinalIgnoreCase) == true &&
                NativeLibrary.TryLoad(Systemd, out var library))
            {
                var supported = NativeLibrary.TryGetExport(library, "sd_bus_get_property_trivial", out _);
                NativeLibrary.Free(library);
                if (supported && sd_bus_open_user(out bus) >= 0)
                    sd_bus_set_method_call_timeout(bus, 200_000);
            }
        }
        else if (!string.IsNullOrEmpty(Environment.GetEnvironmentVariable("DISPLAY")) &&
                 NativeLibrary.TryLoad(Dpms, out var library))
        {
            NativeLibrary.Free(library);
            display = xcb_connect(0, 0);
        }
    }

    public SystemCounters ReadCounters()
    {
        using var stat = File.OpenText("/proc/stat");
        var line = stat.ReadLine() ?? throw new InvalidDataException("/proc/stat 缺少 CPU 统计");
        var fields = line.Split(' ', StringSplitOptions.RemoveEmptyEntries);
        if (fields.Length < 9 || fields[0] != "cpu") throw new InvalidDataException("/proc/stat CPU 格式无效");
        ulong Ticks(int index) => ulong.Parse(fields[index], CultureInfo.InvariantCulture);

        // user and nice already include guest times. Treat iowait as non-busy time.
        var busy = Ticks(1) + Ticks(2) + Ticks(3) + Ticks(6) + Ticks(7) + Ticks(8);
        var idle = Ticks(4) + Ticks(5);

        long? total = null, available = null;
        foreach (var entry in File.ReadLines("/proc/meminfo"))
        {
            if (entry.StartsWith("MemTotal:", StringComparison.Ordinal)) total = Bytes(entry);
            else if (entry.StartsWith("MemAvailable:", StringComparison.Ordinal)) available = Bytes(entry);
            if (total.HasValue && available.HasValue)
                return new SystemCounters(busy, idle, total.Value - available.Value, total.Value);
        }
        throw new InvalidDataException("/proc/meminfo 缺少 MemTotal 或 MemAvailable");
    }

    private static long Bytes(string entry)
    {
        if (!entry.EndsWith(" kB", StringComparison.Ordinal))
            throw new InvalidDataException("/proc/meminfo 内存单位无效");
        return checked(long.Parse(entry.AsSpan()[(entry.IndexOf(':') + 1)..^3], CultureInfo.InvariantCulture) * 1024);
    }

    public bool? DisplayAwake
    {
        get
        {
            if (bus != 0)
            {
                var result = sd_bus_get_property_trivial(bus, Mutter, "/org/gnome/Mutter/DisplayConfig",
                    Mutter, "PowerSaveMode", 0, (byte)'i', out var mode);
                return result >= 0 ? InterpretMode(mode) : null;
            }
            if (display == 0) return null;
            var reply = xcb_dpms_info_reply(display, xcb_dpms_info(display), 0);
            if (reply == null) return null;
            var awake = reply->Enabled == 0 ? null : InterpretMode(reply->PowerLevel);
            NativeMemory.Free(reply);
            return awake;
        }
    }

    // Mutter and X11 DPMS both encode On, Standby, Suspend and Off as 0..3.
    private static bool? InterpretMode(int mode) => mode switch
    {
        0 => true,
        1 or 2 or 3 => false,
        _ => null
    };

    public void Dispose()
    {
        if (display != 0) xcb_disconnect(display);
        if (bus != 0) sd_bus_unref(bus);
        display = bus = 0;
    }

    [StructLayout(LayoutKind.Explicit, Size = 32)]
    private struct DpmsInfo
    {
        [FieldOffset(8)] public ushort PowerLevel;
        [FieldOffset(10)] public byte Enabled;
    }

    [LibraryImport(Xcb)] private static partial nint xcb_connect(nint display, nint screen);
    [LibraryImport(Xcb)] private static partial void xcb_disconnect(nint display);
    [LibraryImport(Dpms)] private static partial uint xcb_dpms_info(nint display);
    [LibraryImport(Dpms)] private static partial DpmsInfo* xcb_dpms_info_reply(nint display, uint cookie, nint error);
    [LibraryImport(Systemd)] private static partial int sd_bus_open_user(out nint bus);
    [LibraryImport(Systemd)] private static partial nint sd_bus_unref(nint bus);
    [LibraryImport(Systemd)] private static partial int sd_bus_set_method_call_timeout(nint bus, ulong microseconds);
    [LibraryImport(Systemd, StringMarshalling = StringMarshalling.Utf8)]
    private static partial int sd_bus_get_property_trivial(nint bus, string service, string path, string contract,
        string property, nint error, byte type, out int value);
}
