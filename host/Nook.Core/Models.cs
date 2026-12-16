namespace Nook.Core;

public sealed record AgentStatus(
    string Name, string Service, string Discovery, string Usb, bool UsbEnabled,
    string Metrics, string? Codex, IReadOnlyList<DisplayStatus> Displays,
    IReadOnlyList<PairingRequest> Pending, string? Error);

public sealed record PairingRequest(string Code, string Model);

public sealed record DisplayStatus(string Id, string Model, string? Alias, int Usb, int Wifi)
{
    public const int MaxNameLength = 32;
    public string Name => Alias ?? Model;
    public int Channels => Usb + Wifi;
    public string Summary => $"{Name} · {Id} · {Transport}";

    private string Transport => (Usb, Wifi) switch
    {
        (0, 0) => "离线",
        (1, 0) => "USB",
        (0, 1) => "Wi-Fi",
        (1, 1) => "USB + Wi-Fi",
        _ => $"USB × {Usb} · Wi-Fi × {Wifi}"
    };
}

internal sealed record Metrics(
    long At, double? Cpu, long MemoryUsed, long MemoryTotal, long? Down, long? Up);

internal sealed record Codex(Account[]? Accounts, Usage? Today);
internal sealed record Account(string Name, long ReadAt, QuotaWindow[] Windows);
internal sealed record QuotaWindow(string Name, double Remaining, long? ResetsAt);
internal sealed record Usage(long TotalTokens, long Input, long Output, long Cached, long Calls);
