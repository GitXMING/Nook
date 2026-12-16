using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace Nook.Core;

// Magpie owns both the quota windows and the start of "today". Only summaries leave this machine.
internal sealed class Magpie : IDisposable
{
    private static readonly string Config = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".config", "magpie", "gateway.json");
    private readonly HttpClient http = new(new HttpClientHandler
    {
        AllowAutoRedirect = false,
        UseCookies = false,
        UseProxy = false
    }) { Timeout = TimeSpan.FromSeconds(8) };

    public async Task<Codex> ReadAsync(CancellationToken token)
    {
        string endpoint;
        try
        {
            using var config = JsonDocument.Parse(await File.ReadAllBytesAsync(Config, token));
            string addr = RequiredText(config.RootElement, "addr");
            if (!ushort.TryParse(addr.AsSpan(addr.LastIndexOf(':') + 1), out ushort port) || port == 0)
                throw new InvalidDataException("Magpie 端口无效");
            endpoint = $"http://127.0.0.1:{port}/v1/magpie/";
        }
        catch (Exception error) when (error is IOException or UnauthorizedAccessException || InvalidData(error))
        {
            Console.Error.WriteLine($"Magpie 配置不可用 ({error.GetType().Name})");
            return new(null, null);
        }

        var accounts = FetchAsync(endpoint + "quotas?kept=1", ReadAccounts, token);
        var today = FetchAsync(endpoint + "usage/requests?period=today&limit=1", ReadUsage, token);
        return new(await accounts, await today);
    }

    private async Task<T?> FetchAsync<T>(string url, Func<JsonElement, T> parse, CancellationToken token)
        where T : class
    {
        try
        {
            using var response = await http.GetAsync(url, token);
            if (response.StatusCode != HttpStatusCode.OK)
                throw new HttpRequestException($"HTTP {(int)response.StatusCode}");
            using var document = JsonDocument.Parse(await response.Content.ReadAsByteArrayAsync(token));
            return parse(document.RootElement);
        }
        catch (Exception error) when (error is HttpRequestException or IOException || InvalidData(error)
            || error is OperationCanceledException && !token.IsCancellationRequested)
        {
            Console.Error.WriteLine($"Magpie {typeof(T).Name} 不可用 ({error.GetType().Name})");
            return null;
        }
    }

    private static bool InvalidData(Exception e) =>
        e is InvalidDataException or JsonException or KeyNotFoundException or FormatException or OverflowException or InvalidOperationException;

    private static string RequiredText(JsonElement item, string key) =>
        item.GetProperty(key).GetString() is { Length: > 0 } value ? value : throw new InvalidDataException(key);

    private static Account[] ReadAccounts(JsonElement root)
    {
        var accounts = new List<Account>();
        foreach (var item in root.GetProperty("data").EnumerateArray())
        {
            if (RequiredText(item, "provider") != "codex") continue;
            // Keep the selection stable if Magpie reorders its list. Never transfer account names.
            var key = SHA256.HashData(Encoding.UTF8.GetBytes(RequiredText(item, "name")));
            string alias = "账号 " + Convert.ToHexString(key.AsSpan(0, 3));
            var windows = item.GetProperty("windows").EnumerateArray().Select(ReadWindow).ToArray();
            long readAt = item.GetProperty("readAt").GetDateTimeOffset().ToUnixTimeMilliseconds();
            accounts.Add(new Account(alias, readAt, windows));
        }
        return [.. accounts];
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
        long? reset = window.TryGetProperty("resetsAt", out var at) && at.ValueKind != JsonValueKind.Null
            ? at.GetDateTimeOffset().ToUnixTimeMilliseconds()
            : null;
        return new(name, remaining, reset);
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
