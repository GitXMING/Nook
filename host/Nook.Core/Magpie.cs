using System.Globalization;
using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace Nook.Core;

// Magpie owns both the quota windows and the start of "today". Only summaries leave this machine.
internal sealed class Magpie(string hostId) : IDisposable
{
    private const string Quotas = "quotas?kept=1&holds=0";
    private const string Ledger = "usage/requests?period=today&limit=1";
    private readonly HttpClient http = new(new HttpClientHandler
    {
        AllowAutoRedirect = false,
        UseCookies = false,
        UseProxy = false
    }) { Timeout = TimeSpan.FromSeconds(8) };

    public async Task<SubscriptionOption[]> ListAccountsAsync(CancellationToken token)
    {
        string endpoint = await EndpointAsync(token);
        using var document = await FetchAsync(endpoint + Quotas, token)
            ?? throw new IOException("无法读取 Magpie 额度缓存，请检查本机网关");
        return Parse(() => Cards(document.RootElement).Select(c => c.Option).Distinct().ToArray())
            ?? throw new IOException("Magpie 订阅列表格式无效");
    }

    public async Task<AiSummary> ReadAsync(UsageSharing sharing, CancellationToken token)
    {
        bool quotas = sharing.Accounts.Length > 0;
        Usage? total = null;
        ProviderUsage[]? providers = null;
        Account[]? accounts = null;
        try
        {
            string endpoint = await EndpointAsync(token);
            var usage = sharing.Total || sharing.Providers ? ReadUsageAsync() : Task.CompletedTask;
            var subscriptions = quotas ? ReadQuotasAsync() : Task.CompletedTask;
            await Task.WhenAll(usage, subscriptions);

            async Task ReadUsageAsync()
            {
                using var document = await FetchAsync(endpoint + Ledger, token);
                if (document == null) return;
                var root = document.RootElement;
                if (sharing.Total) total = Parse(() => ReadUsage(root));
                if (sharing.Providers) providers = Parse(() => ReadProviders(root));
            }

            async Task ReadQuotasAsync()
            {
                using var document = await FetchAsync(endpoint + Quotas, token);
                if (document == null) return;
                accounts = Parse(() => Cards(document.RootElement)
                    .Where(c => sharing.Accounts.Contains(c.Option.Id))
                    .GroupBy(c => c.Option, c => c.Card).Select(ReadAccount).ToArray());
            }
        }
        catch (IOException error)
        {
            Console.Error.WriteLine(error.Message);
        }
        return new AiSummary("Magpie", DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(), sharing.Total,
            sharing.Providers, quotas, total, providers, accounts);
    }

    private static string ConfigPath()
    {
        if (Environment.GetEnvironmentVariable("NOOK_MAGPIE_CONFIG") is { } file)
        {
            if (!Path.IsPathFullyQualified(file))
                throw new IOException("NOOK_MAGPIE_CONFIG 应为 gateway.json 的绝对路径");
            return file;
        }
        var root = Environment.GetEnvironmentVariable("XDG_CONFIG_HOME");
        // Match Magpie's appdir.rooted, including a path rooted on the current Windows drive.
        if (!string.IsNullOrEmpty(root) && (Path.IsPathFullyQualified(root) ||
            OperatingSystem.IsWindows() && root[0] is '\\' or '/'))
            return Path.Combine(root, "magpie", "gateway.json");
        var home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
        if (home.Length == 0) throw new IOException("找不到本机用户目录");
        return Path.Combine(home, ".config", "magpie", "gateway.json");
    }

    private static async Task<string> EndpointAsync(CancellationToken token)
    {
        var file = ConfigPath();
        try
        {
            using var config = JsonDocument.Parse(await File.ReadAllBytesAsync(file, token));
            string addr = RequiredText(config.RootElement, "addr");
            int colon = addr.LastIndexOf(':');
            if (colon < 0 || !ushort.TryParse(addr.AsSpan(colon + 1), NumberStyles.None,
                    CultureInfo.InvariantCulture, out ushort port) || port == 0)
                throw new InvalidDataException("Magpie 端口无效");
            return $"http://127.0.0.1:{port}/v1/magpie/";
        }
        catch (Exception error) when (error is IOException or UnauthorizedAccessException || InvalidData(error))
        {
            throw new IOException("无法读取 Magpie 配置，请检查 gateway.json 和网关端口", error);
        }
    }

    private async Task<JsonDocument?> FetchAsync(string url, CancellationToken token)
    {
        try
        {
            using var response = await http.GetAsync(url, token);
            if (response.StatusCode != HttpStatusCode.OK)
                throw new HttpRequestException($"HTTP {(int)response.StatusCode}");
            return JsonDocument.Parse(await response.Content.ReadAsByteArrayAsync(token));
        }
        catch (Exception error) when (error is HttpRequestException or IOException || InvalidData(error)
            || error is OperationCanceledException && !token.IsCancellationRequested)
        {
            Console.Error.WriteLine($"Magpie 网关响应不可用 ({error.GetType().Name})");
            return null;
        }
    }

    private static T? Parse<T>(Func<T?> read) where T : class
    {
        try { return read(); }
        catch (Exception error) when (InvalidData(error))
        {
            Console.Error.WriteLine($"Magpie {typeof(T).Name} 数据无效 ({error.GetType().Name})");
            return null;
        }
    }

    private static bool InvalidData(Exception e) =>
        e is InvalidDataException or JsonException or KeyNotFoundException or FormatException or OverflowException or InvalidOperationException;

    private static string RequiredText(JsonElement item, string key)
    {
        string? value = item.GetProperty(key).GetString();
        if (string.IsNullOrWhiteSpace(value) || value.Any(char.IsControl)) throw new InvalidDataException(key);
        return value;
    }

    private IEnumerable<(SubscriptionOption Option, JsonElement Card)> Cards(JsonElement root)
    {
        foreach (var item in root.GetProperty("data").EnumerateArray())
        {
            // Magpie omits pin for remote or ambiguous cards. Never infer it from a name.
            if (!item.TryGetProperty("pin", out var field) || field.GetString() is not { Length: > 0 } pin) continue;
            var provider = RequiredText(item, "provider");
            if (!pin.StartsWith(provider + "/", StringComparison.Ordinal) || string.IsNullOrWhiteSpace(pin[(provider.Length + 1)..]))
                throw new InvalidDataException("pin");
            var hash = SHA256.HashData(Encoding.UTF8.GetBytes(hostId + pin));
            yield return (new SubscriptionOption(Convert.ToHexStringLower(hash.AsSpan(0, 8)), provider), item);
        }
    }

    private static Account ReadAccount(IGrouping<SubscriptionOption, JsonElement> cards)
    {
        // Plan and balance cards can refer to the same key. Only show a common read time.
        long? readAt = null;
        var windows = Parse<QuotaWindow[]>(() =>
        {
            readAt = cards.Select(c => Timestamp(c, "readAt")).Aggregate((a, b) => a == b ? a : null);
            List<QuotaWindow> result = [];
            bool failed = false;
            foreach (var item in cards)
            {
                if (HasValue(item, "error") || HasValue(item, "readError")) { failed = true; continue; }
                foreach (var window in item.GetProperty("windows").EnumerateArray())
                {
                    // A reset with no fresh reading can contain a synthetic remaining value of 100.
                    if (HasValue(window, "notReadSince")) { failed = true; continue; }
                    if (Flag(window, "text") || Flag(window, "unlimited") || HasValue(window, "balance")) continue;
                    result.Add(ReadWindow(window));
                }
            }
            return failed && result.Count == 0 ? null : [.. result];
        });
        return new Account(cards.Key.Id, cards.Key.Provider, readAt, windows);
    }

    private static bool Flag(JsonElement item, string key) => item.TryGetProperty(key, out var value) && value.GetBoolean();
    private static bool HasValue(JsonElement item, string key) =>
        item.TryGetProperty(key, out var value) && value.ValueKind != JsonValueKind.Null;

    private static long? Timestamp(JsonElement item, string key)
    {
        if (!item.TryGetProperty(key, out var value) || value.ValueKind == JsonValueKind.Null) return null;
        long at = value.GetDateTimeOffset().ToUnixTimeMilliseconds();
        return at >= 0 ? at : throw new InvalidDataException(key);
    }

    private static QuotaWindow ReadWindow(JsonElement window)
    {
        var name = RequiredText(window, "name");
        var parts = name.Split(' ', 2);
        if (parts.Length == 2 && int.TryParse(parts[0], out int n))
        {
            name = parts[1] switch
            {
                "day" or "days" => $"{n} 天",
                "hour" or "hours" => $"{n} 小时",
                _ => name
            };
        }
        double remaining = window.GetProperty("remaining").GetDouble();
        if (remaining is < 0 or > 100) throw new InvalidDataException("remaining");
        return new(name, remaining, Timestamp(window, "resetsAt"));
    }

    private static ProviderUsage[] ReadProviders(JsonElement root)
    {
        HashSet<string> ids = [];
        return root.GetProperty("by").GetProperty("provider").EnumerateArray().Select(item =>
        {
            string id = RequiredText(item, "id");
            if (!ids.Add(id)) throw new InvalidDataException("重复的服务商");
            return new ProviderUsage(id, ReadUsage(item));
        }).ToArray();
    }

    private static Usage ReadUsage(JsonElement root)
    {
        long Count(string field)
        {
            long count = root.GetProperty(field).GetInt64();
            return count >= 0 ? count : throw new InvalidDataException(field);
        }
        // Match Magpie allTokens. Reasoning is already represented in output.
        long input = Count("input");
        long output = Count("output");
        long cached = checked(Count("cache_read") + Count("cache_write"));
        return new(checked(input + output + cached), input, output, cached, Count("calls"));
    }

    public void Dispose() => http.Dispose();
}
