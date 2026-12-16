using System.Text.Json;
using System.Text.Json.Serialization;
using Nook.Core;

namespace Nook.Desktop;

internal sealed class DesktopSettings
{
    private readonly string _file = Path.Combine(PrivateFile.DirectoryPath, "desktop.json");
    public bool ShowOnStart { get; private set; }

    public DesktopSettings()
    {
        if (!File.Exists(_file)) return;
        var preferences = JsonSerializer.Deserialize(File.ReadAllBytes(_file), DesktopJson.Default.DesktopPreferences)
            ?? throw new InvalidDataException("桌面设置无效");
        ShowOnStart = preferences.ShowOnStart;
    }

    public void SetShowOnStart(bool enabled)
    {
        var data = JsonSerializer.SerializeToUtf8Bytes(new DesktopPreferences(enabled), DesktopJson.Default.DesktopPreferences);
        PrivateFile.Write(_file, data, overwrite: true);
        ShowOnStart = enabled;
    }
}

internal sealed record DesktopPreferences(bool ShowOnStart);

[JsonSourceGenerationOptions(PropertyNamingPolicy = JsonKnownNamingPolicy.CamelCase,
    RespectRequiredConstructorParameters = true, UnmappedMemberHandling = JsonUnmappedMemberHandling.Disallow)]
[JsonSerializable(typeof(DesktopPreferences))]
internal partial class DesktopJson : JsonSerializerContext;
