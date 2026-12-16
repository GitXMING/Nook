# 一台电脑与多块显示屏

**状态**　方向已确认，仅作规划，未实施、未验收。

[开发路线](../../../docs/DEVELOPMENT.md) · [桌面管理](desktop-management.md) · [Android 看板](android-widgets.md)

```mermaid
flowchart LR
    H["同一台电脑 · NookServer"] --> A["显示设备 A 的授权"]
    H --> B["显示设备 B 的授权"]
    A --> U["USB · Peer"]
    A --> W["Wi-Fi · Peer"]
    U --> P["平板 A · HostConnections"]
    W --> P
    B --> V["Wi-Fi · Peer"]
    V --> T["手机 B · HostConnections"]
```

上图是目标状态。电脑应显示 **2 台在线设备、3 条通道**。撤销平板 A 的授权时，两条属于 A 的通道一起断开，手机 B 继续接收数据。

## 当前限制

一块平板已经可以切换多台电脑。反过来，[ServerIdentity.Pair](../../../host/Nook.Core/Network/ServerIdentity.cs) 只保存一个 `tablet.sha256`，[NookServer.ApproveAsync](../../../host/Nook.Core/Network/NookServer.cs#L66) 批准新配对会断开已有的全部活动连接。`ConnectionCount` 按活动连接计数，把它直接改成“设备数”会把双通道平板算两次。

## v0.2 · 独立配对与撤销

1. **一台显示设备一份授权**　继续由电脑用户核对比对码。为每份配对记录保留可区分的身份和凭据摘要，按授权归属管理连接。名称、IP 和 USB 序列号不能代替配对身份。多台设备共用一个令牌会导致无法单独撤销。
2. **按设备管理通道**　同一台显示设备用同一份授权连接这台电脑的 USB 和 Wi-Fi。区分已授权、在线和待确认。断开最后一条通道只改变在线状态。明确撤销后，该设备所有通道停止接收数据，旧凭据重连失败，其他设备不受影响。
3. **同步所有管理入口**　授权记录由 `Nook.Core` 持有。[Agent.Status](../../../host/Nook.Core/Agent.cs)、[AgentMenu](../../../host/Nook.Desktop/AgentMenu.cs)、[LocalControl](../../../host/Nook.Core/LocalControl.cs) 和 [命令行帮助](../../../host/Nook.Agent/Program.cs) 一起改。即使正式窗口尚未交付，也要能看清操作对象并单独撤销。管理操作留在本机。
4. **共用采集，独立展示**　沿用 [NookServer.Broadcast](../../../host/Nook.Core/Network/NookServer.cs#L121) 的共享编码与独立队列。各屏独立选择电脑、主题和联动权限。每块屏只响应当前电脑、当前通道的新事件，换页或断线不触发亮灭屏。

## USB 的单独限制

当前 [UsbBridge.RefreshAsync](../../../host/Nook.Core/UsbBridge.cs#L35) 选取一个 USB 设备，只保存一个 `ownedSerial`。[Agent.MaintainConnectionsAsync](../../../host/Nook.Core/Agent.cs#L115) 在已有 USB 连接时跳过刷新。先验证多台 Wi-Fi 设备以及一台 USB 与其他 Wi-Fi 设备共存。多台同时插线需另行覆盖逐台发现、建立转发、拔插恢复和退出清理，只能移除本实例建立的转发。

## 实施前待定

确定设备在电脑端的标识与命名方式、既有单设备授权的迁移规则，以及多路 USB 同时接入的交付阶段。首次升级涉及授权记录，需先明确是否保留原配对及其验证方法，不可静默扩大授权。

## 验收依据

按图核对设备与通道数、重启后各自重连、撤销单台后其他屏持续更新。再让一块屏切到另一台电脑，核对各屏的历史、连接提示和联动归属。分别记录 Wi-Fi、多种通道混用和多路 USB 的覆盖范围，不能把双通道当成多设备验证。
