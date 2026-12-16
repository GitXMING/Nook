namespace Nook.Core;

public sealed record AgentStatus(
    string Name, string Service, string Discovery, string Usb, bool UsbEnabled,
    string Metrics, string UsageStatus, string? UsageError, UsageSharing Sharing, IReadOnlyList<DisplayStatus> Displays,
    IReadOnlyList<PairingRequest> Pending, string? Error);

public sealed record PairingRequest(string Code, string Model);

public sealed record DisplayStatus(string Id, string Model, string? Alias, int Usb, int Wifi)
{
    public const int MaxNameLength = 32;
    public string Name => Alias ?? Model;
    public int Channels => Usb + Wifi;
    public string Summary => $"{Name} · {Id} · {Transport}";

    public string Transport => (Usb, Wifi) switch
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

public sealed record SubscriptionOption(string Id, string Provider);

internal sealed record AiSummary(string Source, long? CheckedAt, bool ShareTotal, bool ShareProviders,
    bool ShareQuotas, Usage? Total, ProviderUsage[]? Providers, Account[]? Accounts)
{
    public AiUpdate ChangesSince(AiSummary previous, long sequence)
    {
        // A query timestamp advances even when both responses are unchanged.
        bool ledgerChanged = Total != previous.Total || !Same(Providers, previous.Providers);
        bool quotasChanged = !Same(Accounts, previous.Accounts);
        return new(sequence, CheckedAt ?? throw new InvalidOperationException("缺少本轮查询时间"),
            ledgerChanged ? new(Total, Providers) : null, quotasChanged ? new(Accounts) : null);
    }

    private static bool Same<T>(T[]? left, T[]? right) =>
        left == null ? right == null : right != null && left.SequenceEqual(right);

    public string Status()
    {
        if (CheckedAt is not long at) return $"{Source} · 采集中";
        var parts = new List<string> { Source, DateTimeOffset.FromUnixTimeMilliseconds(at).ToLocalTime().ToString("HH:mm:ss") };
        if (ShareTotal) parts.Add(Total == null ? "总用量不可用" : $"今日 {Total.TotalTokens:N0} Token");
        if (ShareProviders) parts.Add(Providers == null ? "服务商分项不可用" : $"{Providers.Length} 个服务商");
        if (ShareQuotas) parts.Add(Accounts == null ? "额度不可用" : $"{Accounts.Length} 个订阅");
        return string.Join(" · ", parts);
    }
}

internal sealed record ProviderUsage(string Provider, Usage Usage);
internal sealed record Account(string Id, string Provider, long? ReadAt, QuotaWindow[]? Windows)
{
    public bool Equals(Account? other) => other != null && Id == other.Id && Provider == other.Provider &&
        ReadAt == other.ReadAt && (Windows == null ? other.Windows == null :
            other.Windows != null && Windows.SequenceEqual(other.Windows));

    public override int GetHashCode() => HashCode.Combine(Id, Provider, ReadAt);
}
internal sealed record QuotaWindow(string Name, double Remaining, long? ResetsAt);
internal sealed record Usage(long TotalTokens, long Input, long Output, long Cached, long Calls);
