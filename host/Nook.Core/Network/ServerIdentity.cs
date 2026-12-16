using System.Net;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace Nook.Core;

internal sealed record DisplayGrant(string Id, byte[] Hash, string Model, string? Alias)
{
    public static bool ValidModel(string value) => ValidLabel(value, 128);
    public static bool ValidAlias(string value) => ValidLabel(value, DisplayStatus.MaxNameLength);

    private static bool ValidLabel(string value, int limit) =>
        value.Length > 0 && value.Length <= limit && value == value.Trim() &&
        !value.Any(c => char.IsControl(c) || c is '\u2028' or '\u2029');
}

[JsonSourceGenerationOptions(PropertyNamingPolicy = JsonKnownNamingPolicy.CamelCase,
    RespectNullableAnnotations = true, RespectRequiredConstructorParameters = true)]
[JsonSerializable(typeof(DisplayGrant[]))]
internal partial class GrantJson : JsonSerializerContext;

internal sealed class ServerIdentity : IDisposable
{
    private const string HostName = "nook.local";
    private readonly string authorizationFile;
    private DisplayGrant[] grants;

    public X509Certificate2 Certificate { get; }
    public string HostId { get; }
    public IReadOnlyList<DisplayGrant> Grants => grants;

    public ServerIdentity(string directory)
    {
        authorizationFile = Path.Combine(directory, "displays.json");
        grants = File.Exists(authorizationFile) ? ReadGrants(authorizationFile) : [];

        string file = Path.Combine(directory, "identity.pfx");
        if (!File.Exists(file))
        {
            if (grants.Length != 0)
                throw new InvalidDataException("已配对的主机缺少证书，无法确认原有身份");
            CreateCertificate(file);
        }

        // macOS imports a PFX into a temporary keychain. Schannel also needs a key container.
        var storage = OperatingSystem.IsLinux()
            ? X509KeyStorageFlags.EphemeralKeySet
            : X509KeyStorageFlags.DefaultKeySet;
        Certificate = X509CertificateLoader.LoadPkcs12FromFile(file, string.Empty, storage);
        if (!Certificate.HasPrivateKey || !Certificate.MatchesHostname(HostName, false, false))
        {
            Certificate.Dispose();
            throw new InvalidDataException("主机证书缺少私钥或主机名不匹配");
        }
        HostId = Convert.ToHexStringLower(Certificate.GetCertHash(HashAlgorithmName.SHA256));
    }

    private static DisplayGrant[] ReadGrants(string path)
    {
        var records = JsonSerializer.Deserialize(File.ReadAllBytes(path), GrantJson.Default.DisplayGrantArray)
            ?? throw new InvalidDataException("本地配对列表无效");
        var ids = new HashSet<string>();
        var hashes = new HashSet<string>();
        foreach (var record in records)
        {
            if (record == null || record.Id.Length != 8 ||
                record.Id.AsSpan().ContainsAnyExcept("0123456789abcdef") || !ids.Add(record.Id) ||
                record.Hash.Length != SHA256.HashSizeInBytes || !hashes.Add(Convert.ToHexString(record.Hash)) ||
                !DisplayGrant.ValidModel(record.Model) ||
                record.Alias != null && !DisplayGrant.ValidAlias(record.Alias))
                throw new InvalidDataException("本地配对记录无效或重复");
        }
        return records;
    }

    public DisplayGrant? Find(byte[] hash) =>
        grants.FirstOrDefault(g => CryptographicOperations.FixedTimeEquals(g.Hash, hash));

    public string Pair(byte[] hash, string model)
    {
        string id;
        do id = Convert.ToHexStringLower(RandomNumberGenerator.GetBytes(4));
        while (grants.Any(g => g.Id == id));
        Save([.. grants, new DisplayGrant(id, hash, model, null)]);
        return id;
    }

    public void Rename(string id, string name)
    {
        string? alias = name.Length == 0 ? null : name.Trim();
        if (alias != null && !DisplayGrant.ValidAlias(alias))
            throw new InvalidOperationException($"名称应为 1 至 {DisplayStatus.MaxNameLength} 个字符，不能包含控制字符");
        var grant = RequireGrant(id);
        Replace(grant with { Alias = alias });
    }

    public void UpdateModel(DisplayGrant grant, string model)
    {
        if (grant.Model != model) Replace(grant with { Model = model });
    }

    private DisplayGrant RequireGrant(string id) => grants.FirstOrDefault(g => g.Id == id)
        ?? throw new InvalidOperationException("未找到指定的显示设备");

    private void Replace(DisplayGrant updated) =>
        Save(grants.Select(g => g.Id == updated.Id ? updated : g).ToArray());

    public void Unpair(string id)
    {
        var grant = RequireGrant(id);
        Save(grants.Where(g => g != grant).ToArray());
    }

    private void Save(DisplayGrant[] updated)
    {
        // Only publish the new authorizations after the atomic replacement succeeds.
        var data = JsonSerializer.SerializeToUtf8Bytes(updated, GrantJson.Default.DisplayGrantArray);
        WritePrivateFile(authorizationFile, data, overwrite: true);
        grants = updated;
    }

    private static void CreateCertificate(string file)
    {
        using var key = ECDsa.Create(ECCurve.NamedCurves.nistP256);
        var request = new CertificateRequest($"CN={HostName}", key, HashAlgorithmName.SHA256);
        var names = new SubjectAlternativeNameBuilder();
        names.AddDnsName(HostName);
        names.AddIpAddress(IPAddress.Loopback);
        request.CertificateExtensions.Add(names.Build());
        request.CertificateExtensions.Add(new X509BasicConstraintsExtension(false, false, 0, true));
        request.CertificateExtensions.Add(new X509EnhancedKeyUsageExtension(
            [new Oid("1.3.6.1.5.5.7.3.1")], false));

        var now = DateTimeOffset.UtcNow;
        using var certificate = request.CreateSelfSigned(now.AddMinutes(-5), now.AddYears(10));
        byte[] pfx = certificate.Export(X509ContentType.Pfx, string.Empty);
        try
        {
            WritePrivateFile(file, pfx, overwrite: false);
        }
        finally
        {
            CryptographicOperations.ZeroMemory(pfx);
        }
    }

    private static void WritePrivateFile(string file, byte[] contents, bool overwrite)
    {
        var options = new FileStreamOptions { Mode = FileMode.CreateNew, Access = FileAccess.Write };
        if (!OperatingSystem.IsWindows())
            options.UnixCreateMode = UnixFileMode.UserRead | UnixFileMode.UserWrite;

        string temporary = file + "." + Path.GetRandomFileName();
        try
        {
            using (var stream = new FileStream(temporary, options))
                stream.Write(contents);
            File.Move(temporary, file, overwrite);
        }
        finally
        {
            File.Delete(temporary);
        }
    }

    public void Dispose() => Certificate.Dispose();
}
