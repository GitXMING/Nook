using System.IO.Pipes;

namespace Nook.Core;

// Separate from the network protocol. Only the same OS user can manage a running Nook instance.
public static class LocalControl
{
    private static readonly string Pipe = "nook-" + Environment.UserName;
    private const PipeOptions Options = PipeOptions.Asynchronous | PipeOptions.CurrentUserOnly;

    public static async Task<string> SendAsync(string[] args, CancellationToken token)
    {
        using var pipe = new NamedPipeClientStream(".", Pipe, PipeDirection.InOut, Options);
        await pipe.ConnectAsync(2_000, token);
        using (var writer = new StreamWriter(pipe, leaveOpen: true))
            await writer.WriteLineAsync(string.Join(' ', args));
        using var reader = new StreamReader(pipe, leaveOpen: true);
        var reply = await reader.ReadToEndAsync(token);
        if (reply.StartsWith("error ", StringComparison.Ordinal))
            throw new InvalidOperationException(reply[6..]);
        if (reply.Length == 0) throw new IOException("Nook 本机连接已关闭");
        return reply;
    }

    internal static async Task ListenAsync(Agent agent, CancellationToken token)
    {
        while (!token.IsCancellationRequested)
        {
            using var pipe = new NamedPipeServerStream(Pipe, PipeDirection.InOut, 1, PipeTransmissionMode.Byte, Options);
            await pipe.WaitForConnectionAsync(token);
            using var timeout = CancellationTokenSource.CreateLinkedTokenSource(token);
            timeout.CancelAfter(TimeSpan.FromSeconds(10));
            try
            {
                using var reader = new StreamReader(pipe, leaveOpen: true);
                using var writer = new StreamWriter(pipe, leaveOpen: true);
                string? line = await reader.ReadLineAsync(timeout.Token);
                if (line == null) continue;
                string reply;
                try
                {
                    reply = await ExecuteAsync(agent, line.Split(' ', StringSplitOptions.RemoveEmptyEntries));
                }
                catch (Exception ex) when (ex is InvalidOperationException or IOException or UnauthorizedAccessException)
                {
                    reply = "error " + ex.Message;
                }
                await writer.WriteAsync(reply.AsMemory(), timeout.Token);
            }
            catch (Exception ex) when (!token.IsCancellationRequested && ex is IOException or OperationCanceledException)
            {
                Console.Error.WriteLine("本机管理连接中断或超时");
            }
        }
    }

    private static async Task<string> ExecuteAsync(Agent agent, string[] command)
    {
        switch (command)
        {
            case ["status"]:
                var state = agent.Status;
                var rows = new List<string> { state.Name, state.Service, state.Discovery, state.Usb, state.Metrics };
                if (state.Codex != null) rows.Add(state.Codex);
                if (state.Error != null) rows.Add(state.Error);
                rows.Add(state.Paired ? "已配对" : "未配对");
                foreach (var code in state.PendingCodes)
                    rows.Add($"待确认 {code} · 请与平板核对后再授权");
                return string.Join(Environment.NewLine, rows);
            case ["approve", var code]:
                await agent.ApproveAsync(code);
                return "已确认配对";
            case ["reject", var code]:
                await agent.RejectAsync(code);
                return "已拒绝配对";
            case ["unpair", "--confirm"]:
                await agent.UnpairAsync();
                return "已撤销平板授权";
            case ["usb-on"] or ["usb-off"]:
                await agent.SetUsbEnabledAsync(command[0] == "usb-on");
                return agent.Status.Usb;
            default:
                throw new InvalidOperationException("不支持该指令，运行 nook-agent --help 查看用法");
        }
    }
}
