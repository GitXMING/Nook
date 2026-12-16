using System.Runtime.InteropServices;
using Nook.Core;

if (args is ["--help"] or ["-h"])
{
    Console.WriteLine("""
        nook-agent                    在前台运行无桌面主机端
        nook-agent status             查看当前用户的主机状态及待确认比对码
        nook-agent approve <比对码>   核对后同意配对，替换之前的平板
        nook-agent reject <比对码>    拒绝配对
        nook-agent unpair --confirm   撤销当前平板授权
        nook-agent usb-on | usb-off   恢复或暂停 Nook 的 USB 转发
        """);
    return 0;
}

using var quit = new CancellationTokenSource();
Console.CancelKeyPress += (_, e) => { e.Cancel = true; quit.Cancel(); };
using var termination = OperatingSystem.IsWindows() ? null :
    PosixSignalRegistration.Create(PosixSignal.SIGTERM, context => { context.Cancel = true; quit.Cancel(); });

try
{
    if (args.Length != 0)
    {
        Console.WriteLine(await LocalControl.SendAsync(args, quit.Token));
        return 0;
    }
    await using var agent = new Agent();
    await agent.StartAsync(quit.Token);
    Console.WriteLine($"Nook · {agent.Status.Name} 已启动。另开终端运行 nook-agent status 查看状态。");
    await agent.WaitForShutdownAsync(quit.Token);
    return 0;
}
catch (OperationCanceledException) when (quit.IsCancellationRequested)
{
    return 0;
}
catch (TimeoutException)
{
    Console.Error.WriteLine("未连接到当前用户的 Nook 主机端");
    return 1;
}
catch (Exception error)
{
    Console.Error.WriteLine(error.Message);
    return 1;
}
