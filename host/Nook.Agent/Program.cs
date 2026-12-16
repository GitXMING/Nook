using System.Runtime.InteropServices;
using Nook.Core;

if (args is ["--help"] or ["-h"])
{
    Console.WriteLine("""
        nook-agent                          在前台运行无桌面主机端
        nook-agent status                   查看设备编号、在线通道和待确认比对码
        nook-agent approve <比对码>         核对后新增一台显示设备
        nook-agent reject <比对码>          拒绝本次申请
        nook-agent rename <编号> <名称>     设置这台设备在本机显示的名称
        nook-agent reset-name <编号>        恢复显示设备型号
        nook-agent unpair <编号> --confirm  撤销指定设备的全部通道授权
        nook-agent usb-on | usb-off         恢复或暂停 Nook 的 USB 转发
        nook-agent magpie list              查询本机可选的匿名订阅编号
        nook-agent magpie share <共享项...>  替换本机所有已配对屏幕的共享范围
                                            可选 total、providers 和订阅编号，用空格分隔
        nook-agent magpie off               停止采集与共享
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
