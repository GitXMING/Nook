using System.ComponentModel;
using System.Runtime.InteropServices;

namespace Nook.Core;

internal sealed unsafe partial class WindowsProbe : ISystemProbe
{
    private static readonly Guid SessionDisplayStatus = new("2B84C20E-AD23-4DDF-93DB-05FFBD7EFCA5");
    private const uint NotifyCallback = 2;
    private const uint PowerSettingChange = 0x8013;
    private GCHandle contextHandle;
    private nint registration;
    private volatile int display = -1;

    public WindowsProbe()
    {
        if (!Environment.UserInteractive) return;
        contextHandle = GCHandle.Alloc(this);
        var recipient = new Subscription { Callback = &OnPowerChange, Context = GCHandle.ToIntPtr(contextHandle) };
        var error = PowerSettingRegisterNotification(in SessionDisplayStatus, NotifyCallback, &recipient, out registration);
        if (error != 0)
        {
            contextHandle.Free();
            throw new Win32Exception((int)error);
        }
    }

    public string Name => Environment.MachineName;
    public bool? DisplayAwake => display switch { 0 => false, 1 or 2 => true, _ => null };

    // Power callbacks can arrive on any thread. Dispatch changes only on the sampler's thread.
    [UnmanagedCallersOnly]
    private static uint OnPowerChange(nint context, uint type, PowerSetting* change)
    {
        if (type == PowerSettingChange && change != null &&
            change->Key == SessionDisplayStatus && change->Length == sizeof(int) &&
            GCHandle.FromIntPtr(context).Target is WindowsProbe probe)
            probe.display = change->Value;
        return 0;
    }

    public SystemCounters ReadCounters()
    {
        if (GetSystemTimes(out var idle, out var kernel, out var user) == 0)
            throw new Win32Exception(Marshal.GetLastPInvokeError());
        var memory = new MemoryStatus { Length = (uint)sizeof(MemoryStatus) };
        if (GlobalMemoryStatusEx(ref memory) == 0)
            throw new Win32Exception(Marshal.GetLastPInvokeError());
        // GetSystemTimes includes idle in kernel time.
        return new SystemCounters(kernel - idle + user, idle, memory.Total - memory.Available, memory.Total);
    }

    public void Dispose()
    {
        if (registration == 0) return;
        var error = PowerSettingUnregisterNotification(registration);
        if (error != 0) throw new Win32Exception((int)error);
        registration = 0;
        contextHandle.Free();
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct Subscription
    {
        public delegate* unmanaged<nint, uint, PowerSetting*, uint> Callback;
        public nint Context;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct PowerSetting
    {
        public Guid Key;
        public uint Length;
        public int Value;
    }

    [StructLayout(LayoutKind.Explicit, Size = 64)]
    private struct MemoryStatus
    {
        [FieldOffset(0)] public uint Length;
        [FieldOffset(8)] public long Total;
        [FieldOffset(16)] public long Available;
    }

    [LibraryImport("kernel32.dll", SetLastError = true)]
    private static partial int GetSystemTimes(out ulong idle, out ulong kernel, out ulong user);
    [LibraryImport("kernel32.dll", SetLastError = true)]
    private static partial int GlobalMemoryStatusEx(ref MemoryStatus memory);
    [LibraryImport("powrprof.dll")]
    private static partial uint PowerSettingRegisterNotification(in Guid setting, uint flags, Subscription* recipient, out nint handle);
    [LibraryImport("powrprof.dll")]
    private static partial uint PowerSettingUnregisterNotification(nint handle);
}
