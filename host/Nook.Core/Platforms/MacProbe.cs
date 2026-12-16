using System.ComponentModel;
using System.Runtime.InteropServices;
using System.Text;

namespace Nook.Core;

internal sealed unsafe partial class MacProbe : ISystemProbe
{
    private const string System = "/usr/lib/libSystem.B.dylib";
    private const string IOKit = "/System/Library/Frameworks/IOKit.framework/IOKit";
    private const string CoreGraphics = "/System/Library/Frameworks/CoreGraphics.framework/CoreGraphics";
    private const int HostCpuLoadInfo = 3;
    private const int HostVmInfo64 = 4;

    private readonly long totalMemory = PhysicalMemory();
    public string Name { get; } = ProductName();
    private uint host = mach_host_self();

    private static string ProductName()
    {
        var product = IORegistryEntryFromPath(0, "IODeviceTree:/product");
        if (product == 0) return Environment.MachineName;
        try
        {
            Span<byte> bytes = stackalloc byte[4096];
            uint length = (uint)bytes.Length;
            fixed (byte* p = bytes)
            {
                if (IORegistryEntryGetProperty(product, "product-name", p, ref length) != 0)
                    return Environment.MachineName;
            }
            var name = Encoding.UTF8.GetString(bytes[..(int)length]);
            var end = name.AsSpan().IndexOfAny('(', '\0');
            return (end < 0 ? name : name[..end]).Trim();
        }
        finally
        {
            IOObjectRelease(product);
        }
    }

    private static long PhysicalMemory()
    {
        nuint size = sizeof(long);
        if (sysctlbyname("hw.memsize", out var total, ref size, 0, 0) != 0)
            throw new Win32Exception(Marshal.GetLastPInvokeError());
        return total;
    }

    public bool? DisplayAwake
    {
        get
        {
            // Online includes sleeping displays. An empty list is not a sleep event.
            if (CGGetOnlineDisplayList(0, null, out var count) != 0 || count == 0) return null;
            uint* displays = stackalloc uint[(int)count];
            if (CGGetOnlineDisplayList(count, displays, out var online) != 0 || online == 0) return null;
            for (var i = 0; i < online; i++)
                if (CGDisplayIsAsleep(displays[i]) == 0) return true;
            return false;
        }
    }

    public SystemCounters ReadCounters()
    {
        uint* ticks = stackalloc uint[4];
        uint count = 4;
        var result = host_statistics(host, HostCpuLoadInfo, ticks, ref count);
        if (result != 0) throw new IOException($"host_statistics 失败 ({result})");
        count = (uint)sizeof(VmStatistics) / sizeof(uint);
        result = host_statistics64(host, HostVmInfo64, out var vm, ref count);
        if (result != 0) throw new IOException($"host_statistics64 失败 ({result})");
        var pages = (long)vm.Internal + vm.Wired + vm.Compressor - vm.Purgeable;
        // mach/machine.h CPU_STATE_USER, SYSTEM, IDLE, NICE.
        return new SystemCounters((ulong)ticks[0] + ticks[1] + ticks[3], ticks[2],
            pages * Environment.SystemPageSize, totalMemory);
    }

    // mach/vm_statistics.h, HOST_VM_INFO64_REV1_COUNT (38 natural_t entries).
    [StructLayout(LayoutKind.Explicit, Size = 152)]
    private struct VmStatistics
    {
        [FieldOffset(12)] public uint Wired;
        [FieldOffset(88)] public uint Purgeable;
        [FieldOffset(128)] public uint Compressor;
        [FieldOffset(140)] public uint Internal;
    }

    public void Dispose()
    {
        if (host == 0) return;
        mach_port_deallocate(mach_task_self(), host);
        host = 0;
    }

    [LibraryImport(System)] private static partial uint mach_host_self();
    [LibraryImport(System)] private static partial uint mach_task_self();
    [LibraryImport(System)] private static partial int mach_port_deallocate(uint task, uint port);
    [LibraryImport(System)] private static partial int host_statistics(uint host, int flavor, uint* data, ref uint count);
    [LibraryImport(System)] private static partial int host_statistics64(uint host, int flavor, out VmStatistics data, ref uint count);
    [LibraryImport(System, StringMarshalling = StringMarshalling.Utf8, SetLastError = true)]
    private static partial int sysctlbyname(string key, out long value, ref nuint length, nint newValue, nuint newLength);
    [LibraryImport(IOKit, StringMarshalling = StringMarshalling.Utf8)]
    private static partial uint IORegistryEntryFromPath(uint mainPort, string path);
    [LibraryImport(IOKit, StringMarshalling = StringMarshalling.Utf8)]
    private static partial int IORegistryEntryGetProperty(uint entry, string key, byte* value, ref uint size);
    [LibraryImport(IOKit)] private static partial int IOObjectRelease(uint entry);
    [LibraryImport(CoreGraphics)] private static partial int CGGetOnlineDisplayList(uint limit, uint* displays, out uint count);
    [LibraryImport(CoreGraphics)] private static partial uint CGDisplayIsAsleep(uint display);
}
