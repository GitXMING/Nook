using System.IO.Pipes;

namespace Nook.Core;

// Separate from the network protocol. Only the same OS user can manage a running Nook instance.
public static class LocalControl
{
    private static readonly string Pipe = "nook-" + Environment.UserName;
    private const PipeOptions Options = PipeOptions.Asynchronous | PipeOptions.CurrentUserOnly;

    public static async Task<string> SendAsync(string[] args, CancellationToken token)
    {
        if (args.Any(arg => arg.Contains('\n') || arg.Contains('\r')))
            throw new InvalidOperationException("本机命令不能包含换行符");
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
                    reply = await ExecuteAsync(agent, line.Split(' ', 3, StringSplitOptions.RemoveEmptyEntries));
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
                rows.Add(state.UsageStatus);
                if (state.UsageError != null) rows.Add(state.UsageError);
                if (state.Sharing.Enabled)
                {
                    var scope = state.Sharing;
                    rows.Add("共享范围 · " + string.Join(' ', new[] { scope.Total ? "total" : null,
                        scope.Providers ? "providers" : null }.Where(s => s != null).Concat(scope.Accounts)));
                }
                if (state.Error != null) rows.Add(state.Error);
                foreach (var display in state.Displays)
                    rows.Add(display.Summary);
                foreach (var request in state.Pending)
                    rows.Add($"待确认 {request.Code} · {request.Model} · 请核对设备上的比对码");
                return string.Join(Environment.NewLine, rows);
            case ["approve", var code]:
                await agent.ApproveAsync(code);
                return "已确认配对";
            case ["reject", var code]:
                await agent.RejectAsync(code);
                return "已拒绝配对";
            case ["rename", var id, var name]:
                await agent.RenameAsync(id, name);
                return "已更新设备名称";
            case ["reset-name", var id]:
                await agent.RenameAsync(id, "");
                return "已恢复设备型号";
            case ["unpair", var id, "--confirm"]:
                await agent.UnpairAsync(id);
                return "已撤销指定设备的授权";
            case ["magpie", "list"]:
                var accounts = await agent.ListAccountsAsync();
                var selected = agent.Status.Sharing.Accounts;
                return accounts.Length == 0 ? "没有可选的订阅" : string.Join(Environment.NewLine,
                    accounts.Select(a => $"{a.Id} · {a.Provider}" + (selected.Contains(a.Id) ? " · 已共享" : "")));
            case ["magpie", "share", var fields]:
                var choices = fields.Split(' ', StringSplitOptions.RemoveEmptyEntries);
                if (choices.Length == 0 || choices.Distinct().Count() != choices.Length)
                    throw new InvalidOperationException("请选择共享项，不能重复");
                await agent.SetSharingAsync(new UsageSharing(choices.Contains("total"), choices.Contains("providers"),
                    choices.Where(c => c is not ("total" or "providers")).ToArray()));
                return "已更新本机所有已配对屏幕的 Magpie 共享范围";
            case ["magpie", "off"]:
                await agent.SetSharingAsync(UsageSharing.Off);
                return "已关闭 Magpie 共享";
            case ["usb-on"] or ["usb-off"]:
                await agent.SetUsbEnabledAsync(command[0] == "usb-on");
                return agent.Status.Usb;
            default:
                throw new InvalidOperationException("不支持该指令，运行 nook-agent --help 查看用法");
        }
    }
}
