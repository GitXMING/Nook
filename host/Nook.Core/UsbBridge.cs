using System.Diagnostics;

namespace Nook.Core;

internal sealed class UsbBridge
{
    private const string PackageName = "com.yakun.nook";
    private static readonly string Port = $"tcp:{Agent.Port}";
    private readonly string? adb = FindAdb();
    private string? ownedSerial;

    private static string? FindAdb()
    {
        string binary = OperatingSystem.IsWindows() ? "adb.exe" : "adb";
        var paths = new List<string>();
        // GUI apps often lack the shell PATH. Prefer installed tools over removable SDK volumes.
        if (OperatingSystem.IsMacOS()) paths.AddRange(["/opt/homebrew/bin", "/usr/local/bin"]);
        paths.AddRange((Environment.GetEnvironmentVariable("PATH") ?? "")
            .Split(Path.PathSeparator, StringSplitOptions.RemoveEmptyEntries));
        foreach (string variable in new[] { "ANDROID_HOME", "ANDROID_SDK_ROOT" })
        {
            if (Environment.GetEnvironmentVariable(variable) is { Length: > 0 } root)
                paths.Add(Path.Combine(root, "platform-tools"));
        }
        string home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
        if (OperatingSystem.IsMacOS()) paths.Add(Path.Combine(home, "Library/Android/sdk/platform-tools"));
        if (OperatingSystem.IsLinux()) paths.Add(Path.Combine(home, "Android/Sdk/platform-tools"));
        if (OperatingSystem.IsWindows())
            paths.Add(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "Android", "Sdk", "platform-tools"));

        return paths.Where(Path.IsPathFullyQualified).Select(dir => Path.Combine(dir, binary)).FirstOrDefault(File.Exists);
    }

    public async Task<string> RefreshAsync(CancellationToken token)
    {
        if (adb == null) return "未找到 adb · 可用局域网连接";
        var devices = await RunAsync(token, "devices", "-l");
        if (!devices.Split('\n').Any(row =>
                row.Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries) is [_, "device", ..]))
            return "等待连接 USB";

        // -d selects a physical USB transport even when emulators or network devices are present.
        string serial = await RunAsync(token, "-d", "get-serialno");
        if (serial.Length == 0 || serial == "unknown") return "等待 USB 设备授权";
        string? destination = await DestinationAsync(serial, token);
        if (destination != null) return destination == Port ? "USB 转发就绪" : "USB 端口被占用";
        if (!(await RunAsync(token, "-s", serial, "shell", "pm", "path", PackageName)).StartsWith("package:", StringComparison.Ordinal))
            return "请在平板上安装 Nook";
        await RunAsync(token, "-s", serial, "reverse", "--no-rebind", Port, Port);
        ownedSerial = serial;
        return "USB 转发就绪";
    }

    public async Task StopAsync()
    {
        if (ownedSerial is not { } serial) return;
        if (await DestinationAsync(serial, CancellationToken.None) == Port)
            await RunAsync(CancellationToken.None, "-s", serial, "reverse", "--remove", Port);
        ownedSerial = null;
    }

    private async Task<string?> DestinationAsync(string serial, CancellationToken token)
    {
        var forwards = await RunAsync(token, "-s", serial, "reverse", "--list");
        foreach (var row in forwards.Split('\n', StringSplitOptions.TrimEntries))
        {
            if (row.Split(' ', StringSplitOptions.RemoveEmptyEntries) is [_, var from, var to] && from == Port)
                return to;
        }
        return null;
    }

    private async Task<string> RunAsync(CancellationToken token, params string[] arguments)
    {
        var info = new ProcessStartInfo(adb!)
        {
            UseShellExecute = false,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            CreateNoWindow = true
        };
        foreach (var argument in arguments) info.ArgumentList.Add(argument);
        using var process = Process.Start(info) ?? throw new IOException("无法启动 adb");
        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(token);
        timeout.CancelAfter(TimeSpan.FromSeconds(5));
        try
        {
            Task<string> stdout = process.StandardOutput.ReadToEndAsync(timeout.Token);
            Task<string> stderr = process.StandardError.ReadToEndAsync(timeout.Token);
            await process.WaitForExitAsync(timeout.Token);
            await Task.WhenAll(stdout, stderr);
            if (process.ExitCode != 0) throw new IOException("请检查 USB 连接和调试授权");
            return (await stdout).Trim();
        }
        catch (OperationCanceledException)
        {
            if (!process.HasExited) process.Kill();
            token.ThrowIfCancellationRequested();
            throw new IOException("adb 响应超时");
        }
    }
}
