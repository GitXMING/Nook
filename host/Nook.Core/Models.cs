namespace Nook.Core;

public sealed record AgentStatus(
    string Name, string Service, string Discovery, string Usb, bool UsbEnabled,
    string Metrics, string? Codex, bool Paired, IReadOnlyList<string> PendingCodes, string? Error);

internal sealed record Metrics(
    long At, double? Cpu, long MemoryUsed, long MemoryTotal, long? Down, long? Up);

internal sealed record Codex(Account[]? Accounts, Usage? Today);
internal sealed record Account(string Name, long ReadAt, QuotaWindow[] Windows);
internal sealed record QuotaWindow(string Name, double Remaining, long? ResetsAt);
internal sealed record Usage(long TotalTokens, long Input, long Output, long Cached, long Calls);
