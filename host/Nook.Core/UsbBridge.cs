using System.ComponentModel;
using System.Diagnostics;
using System.Globalization;
using System.Text;

namespace Nook.Core;

internal sealed class UsbBridge
{
    private const string PackageName = "com.yakun.nook";
    // External changes to reverse ports do not produce USB attach or detach events.
    private static readonly TimeSpan ForwardCheckInterval = TimeSpan.FromMinutes(1);
    private static readonly string Port = $"tcp:{Agent.Port}";
    private readonly string? adb = FindAdb();
    private Process? tracker;
    private Task<HashSet<string>>? update;
    private Dictionary<string, Forward> forwards = [];

    private sealed class Forward(string transport)
    {
        public string Transport { get; } = transport;
        public long? VerifiedAt { get; set; }
        public bool Owned { get; set; }
    }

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
        try
        {
            // On Windows "devices -l" can omit the bus path even for physical USB devices.
            if (tracker == null)
            {
                tracker = Start("track-devices", "--proto-text");
                tracker.BeginErrorReadLine();
                update = ReadDevicesAsync(tracker.StandardOutput);
                await update.WaitAsync(TimeSpan.FromSeconds(5), token);
            }
            await ApplyChangesAsync(tracker);
        }
        catch (Exception ex) when (ex is IOException or TimeoutException or OperationCanceledException)
        {
            // Transport IDs can be reused by the next ADB server.
            forwards.Clear();
            await StopTrackerAsync();
            token.ThrowIfCancellationRequested();
            throw new IOException("无法跟踪 USB 设备，请检查 adb 是否支持 track-devices --proto-text", ex);
        }

        if (forwards.Count == 0) return "等待 USB 设备连接或授权";
        var states = await Task.WhenAll(forwards.Values.Select(f => EnsureForwardAsync(f, token)));
        return "USB · " + string.Join(" · ", states.GroupBy(s => s).Select(group => $"{group.Count()} 台{group.Key}"));
    }

    private async Task ApplyChangesAsync(Process process)
    {
        while (update is { IsCompleted: true } pending)
        {
            update = null;
            var devices = await pending;
            // ADB drops the reverse listener when its transport disconnects.
            forwards = devices.ToDictionary(id => id, id =>
                forwards.TryGetValue(id, out var forward) ? forward : new Forward(id));
            update = ReadDevicesAsync(process.StandardOutput);
        }
    }

    private static async Task<HashSet<string>> ReadDevicesAsync(StreamReader output)
    {
        // The length prefix counts UTF-8 bytes before adb.exe expands LF to CRLF on Windows.
        var header = new char[4];
        if (await output.ReadBlockAsync(header) != header.Length) throw new EndOfStreamException();
        if (!int.TryParse(header, NumberStyles.HexNumber, CultureInfo.InvariantCulture, out int remaining))
            throw new IOException("adb 设备列表长度无效");
        HashSet<string> devices = [];
        bool usb = false, online = false;
        string? id = null;
        while (remaining > 0)
        {
            var line = await output.ReadLineAsync() ?? throw new EndOfStreamException();
            remaining -= Encoding.UTF8.GetByteCount(line) + 1;
            if (line == "  state: DEVICE") online = true;
            else if (line == "  connection_type: USB") usb = true;
            else if (line.StartsWith("  transport_id: ", StringComparison.Ordinal)) id = line["  transport_id: ".Length..];
            else if (line == "}")
            {
                if (online && usb)
                {
                    if (!ulong.TryParse(id, NumberStyles.None, CultureInfo.InvariantCulture, out var value) || value == 0)
                        throw new IOException("adb 传输编号无效");
                    devices.Add(id);
                }
                usb = online = false;
                id = null;
            }
        }
        if (remaining != 0) throw new IOException("adb 设备列表长度不匹配");
        return devices;
    }

    private async Task<string> EnsureForwardAsync(Forward forward, CancellationToken token)
    {
        if (forward.VerifiedAt is long last && Stopwatch.GetElapsedTime(last) < ForwardCheckInterval)
            return "转发就绪";
        var id = forward.Transport;
        try
        {
            string? destination = await DestinationAsync(id, token);
            if (destination != Port) forward.Owned = false;
            if (destination == null)
            {
                var packages = await RunAsync(token, "-t", id, "shell", "pm", "list", "packages", PackageName);
                if (!packages.Split('\n', StringSplitOptions.TrimEntries).Contains($"package:{PackageName}"))
                    return "未安装 Nook";
                // Complete an in-flight bind before shutdown determines which listeners to remove.
                token.ThrowIfCancellationRequested();
                await RunAsync(CancellationToken.None, "-t", id, "reverse", "--no-rebind", Port, Port);
                forward.Owned = true;
            }
            else if (destination != Port) return "端口被占用";
            forward.VerifiedAt = Stopwatch.GetTimestamp();
            return "转发就绪";
        }
        catch (Exception ex) when (ex is IOException or Win32Exception)
        {
            return "转发失败 · " + ex.Message;
        }
    }

    public async Task StopAsync(bool exiting)
    {
        bool keepTracking = false;
        try
        {
            if (tracker is not { HasExited: false }) return;
            await ApplyChangesAsync(tracker);
            // A failed pause must retain ownership of unresolved ports on the same ADB transport.
            keepTracking = !exiting;
            foreach (var forward in forwards.Values) forward.VerifiedAt = null;
            await Task.WhenAll(forwards.Values.Where(f => f.Owned).Select(async f =>
            {
                if (await DestinationAsync(f.Transport, CancellationToken.None) == Port)
                    await RunAsync(CancellationToken.None, "-t", f.Transport, "reverse", "--remove", Port);
                f.Owned = false;
            }));
            keepTracking = false;
        }
        finally
        {
            if (!keepTracking)
            {
                forwards.Clear();
                await StopTrackerAsync();
            }
        }
    }

    private async Task StopTrackerAsync()
    {
        if (tracker == null) return;
        using var process = tracker;
        tracker = null;
        if (!process.HasExited) process.Kill();
        await process.WaitForExitAsync();
        if (update is not { } pending) return;
        update = null;
        try { await pending; }
        catch (EndOfStreamException) { /* Killing the tracker closes the pending device list read. */ }
    }

    private async Task<string?> DestinationAsync(string id, CancellationToken token)
    {
        var mappings = await RunAsync(token, "-t", id, "reverse", "--list");
        foreach (var row in mappings.Split('\n', StringSplitOptions.TrimEntries))
        {
            if (row.Split(' ', StringSplitOptions.RemoveEmptyEntries) is [_, var from, var to] && from == Port)
                return to;
        }
        return null;
    }

    private Process Start(params string[] arguments)
    {
        var info = new ProcessStartInfo(adb!)
        {
            UseShellExecute = false,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            StandardOutputEncoding = Encoding.UTF8,
            CreateNoWindow = true
        };
        foreach (var argument in arguments) info.ArgumentList.Add(argument);
        return Process.Start(info) ?? throw new IOException("无法启动 adb");
    }

    private async Task<string> RunAsync(CancellationToken token, params string[] arguments)
    {
        using var process = Start(arguments);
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
