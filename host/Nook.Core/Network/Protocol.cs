using System.Net.WebSockets;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace Nook.Core;

internal sealed record Request(int V, string Type, string Token, string Model);

internal sealed record Hello(string HostId, string Name) : Message("hello");
internal sealed record Screen(bool Awake) : Message("screen");
internal sealed record Failure(string Message) : Message("error");
internal record Message(string Type)
{
    public int V => Protocol.Version;
}

internal sealed record Snapshot(long Seq, string Name, Metrics Sample, AiSummary? Ai) : Message("snapshot");
internal sealed record SampleUpdate(
    long Seq, long At, double? Cpu, long MemoryUsed, long MemoryTotal, long? Down, long? Up) : Message("metrics");
internal sealed record SharingUpdate(long Seq, AiSummary? Ai) : Message("sharing");
internal sealed record LedgerUpdate(Usage? Total, ProviderUsage[]? Providers);
internal sealed record QuotaUpdate(Account[]? Accounts);
internal sealed record AiUpdate(long Seq, long CheckedAt, LedgerUpdate? Ledger, QuotaUpdate? Quotas) : Message("ai");

[JsonSourceGenerationOptions(PropertyNamingPolicy = JsonKnownNamingPolicy.CamelCase,
    RespectNullableAnnotations = true, RespectRequiredConstructorParameters = true)]
[JsonSerializable(typeof(Request))]
[JsonSerializable(typeof(Hello))]
[JsonSerializable(typeof(Message))]
[JsonSerializable(typeof(Screen))]
[JsonSerializable(typeof(Failure))]
[JsonSerializable(typeof(Snapshot))]
[JsonSerializable(typeof(SampleUpdate))]
[JsonSerializable(typeof(SharingUpdate))]
[JsonSerializable(typeof(AiUpdate))]
internal partial class Protocol : JsonSerializerContext
{
    public const int Version = 4;

    public static async Task<Request?> ReadRequestAsync(WebSocket socket, CancellationToken token)
    {
        // The only client message is the initial pair/auth request. It may span multiple frames.
        byte[] bytes = new byte[1024];
        int length = 0;
        ValueWebSocketReceiveResult frame;
        do
        {
            if (length == bytes.Length)
                throw new InvalidDataException("配对消息过长");
            frame = await socket.ReceiveAsync(bytes.AsMemory(length), token);
            if (frame.MessageType == WebSocketMessageType.Close) return null;
            if (frame.MessageType != WebSocketMessageType.Text)
                throw new InvalidDataException("仅接受文本消息");
            length += frame.Count;
        } while (!frame.EndOfMessage);

        var request = JsonSerializer.Deserialize(bytes.AsSpan(0, length), Default.Request)
            ?? throw new JsonException();
        if (request.V != Version)
            throw new InvalidDataException("协议版本不匹配");
        if (request.Type is not ("auth" or "pair"))
            throw new InvalidDataException("未知的配对操作");
        if (request.Token.Length != 64 || request.Token.AsSpan().ContainsAnyExcept("0123456789abcdef"))
            throw new InvalidDataException("无效的配对凭据");
        if (!DisplayGrant.ValidModel(request.Model))
            throw new InvalidDataException("无效的设备型号");
        return request;
    }
}
