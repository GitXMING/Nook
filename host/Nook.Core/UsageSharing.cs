using System.Text.Json;
using System.Text.Json.Serialization;

namespace Nook.Core;

public sealed record UsageSharing(bool Total, bool Providers, string[] Accounts)
{
    [JsonIgnore]
    public bool Enabled => Total || Providers || Accounts.Length > 0;

    internal static UsageSharing Off { get; } = new(false, false, []);

    internal static UsageSharing Load(string file)
    {
        if (!File.Exists(file)) return Off;
        var value = JsonSerializer.Deserialize(File.ReadAllBytes(file), SharingJson.Default.UsageSharing)
            ?? throw new InvalidDataException("Magpie 共享设置无效");
        value.Validate();
        return value;
    }

    internal void Validate()
    {
        var ids = new HashSet<string>();
        foreach (var id in Accounts)
        {
            if (id is not { Length: 16 } || id.AsSpan().ContainsAnyExcept("0123456789abcdef") || !ids.Add(id))
                throw new InvalidOperationException("订阅编号无效或重复，请通过 magpie list 查看编号");
        }
    }

    internal void Save(string file) =>
        PrivateFile.Write(file, JsonSerializer.SerializeToUtf8Bytes(this, SharingJson.Default.UsageSharing), overwrite: true);
}

[JsonSourceGenerationOptions(PropertyNamingPolicy = JsonKnownNamingPolicy.CamelCase,
    RespectNullableAnnotations = true, RespectRequiredConstructorParameters = true,
    UnmappedMemberHandling = JsonUnmappedMemberHandling.Disallow)]
[JsonSerializable(typeof(UsageSharing))]
internal partial class SharingJson : JsonSerializerContext;
