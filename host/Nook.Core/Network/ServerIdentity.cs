using System.Net;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;

namespace Nook.Core;

internal sealed class ServerIdentity : IDisposable
{
    private const string HostName = "nook.local";
    private readonly string authorizationFile;
    private byte[]? tabletHash;

    public X509Certificate2 Certificate { get; }
    public string HostId { get; }
    public bool Paired => tabletHash != null;

    public ServerIdentity(string directory)
    {
        authorizationFile = Path.Combine(directory, "tablet.sha256");
        if (File.Exists(authorizationFile))
        {
            tabletHash = File.ReadAllBytes(authorizationFile);
            if (tabletHash.Length != SHA256.HashSizeInBytes)
                throw new InvalidDataException("本地配对记录无效");
        }

        string file = Path.Combine(directory, "identity.pfx");
        if (!File.Exists(file))
        {
            if (Paired)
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

    public bool Accepts(byte[] hash) =>
        tabletHash != null && CryptographicOperations.FixedTimeEquals(tabletHash, hash);

    public void Pair(byte[] hash)
    {
        WritePrivateFile(authorizationFile, hash, overwrite: true);
        tabletHash = hash;
    }

    public void Unpair()
    {
        File.Delete(authorizationFile);
        tabletHash = null;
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
