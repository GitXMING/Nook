# Nook 开发路线

[Android](../android/app/build.gradle.kts) 和[主机](../host/Directory.Build.props)当前构建版本均为 **0.1.0**，通信使用[协议 v4](PROTOCOL.md)。[验收现状](#验收现状)按设备和协议区分，阶段编号见[版本规划](#版本规划)。

## 代码入口

| 改动 | 从哪里开始 | [验收](ACCEPTANCE.md#验收矩阵) |
| --- | --- | --- |
| 主机采样与显示事件 | [PlatformMonitor](../host/Nook.Core/Platforms/PlatformMonitor.cs) 负责差分与事件，各系统接口在同级目录 | A3、D2、E2 |
| 采集与推送 | [Agent](../host/Nook.Core/Agent.cs) 调度采样，[NookServer](../host/Nook.Core/Network/NookServer.cs) 按通道分发 | A3、A5、C1 |
| Magpie 共享 | [UsageSharing](../host/Nook.Core/UsageSharing.cs) 定义范围，[Magpie](../host/Nook.Core/Magpie.cs) 取数，[AiPanel](../android/app/src/main/java/com/yakun/nook/ui/AiPanel.kt) 展示摘要 | A4、C2 |
| 配对与通道 | [NookServer](../host/Nook.Core/Network/NookServer.cs)、[UsbBridge](../host/Nook.Core/UsbBridge.cs)、[HostConnections](../android/app/src/main/java/com/yakun/nook/connection/HostConnections.kt) | A2、C1、C3 |
| 主机入口与管理 | [命令行](../host/Nook.Agent/Program.cs)和[桌面版](../host/Nook.Desktop/App.cs)共用 Agent。[AgentMenu](../host/Nook.Desktop/AgentMenu.cs) 管理托盘与[窗口](../host/Nook.Desktop/ManagementWindow.cs)，[DesktopSettings](../host/Nook.Desktop/DesktopSettings.cs) 保存启动偏好 | E1、E2 |
| Android 显示与交互 | [DashboardViewModel](../android/app/src/main/java/com/yakun/nook/DashboardViewModel.kt) 管理选择，[NookApp](../android/app/src/main/java/com/yakun/nook/ui/NookApp.kt) 组织页面，[NookTheme](../android/app/src/main/java/com/yakun/nook/ui/NookTheme.kt) 提供样式 | A1、B1、B2、C2 |
| 看板布局与读数 | [BoardLayout](../android/app/src/main/java/com/yakun/nook/BoardLayout.kt) 展开模板并校验网格，[BoardEditor](../android/app/src/main/java/com/yakun/nook/ui/BoardEditor.kt) 负责显示、编辑与分页，[Metrics](../android/app/src/main/java/com/yakun/nook/ui/Metrics.kt) 绘制读数与曲线 | A3、B3–B5、C2 |
| 屏幕联动 | [HostConnections](../android/app/src/main/java/com/yakun/nook/connection/HostConnections.kt) 处理事件，[DashboardViewModel](../android/app/src/main/java/com/yakun/nook/DashboardViewModel.kt) 判断归属，[MainActivity](../android/app/src/main/java/com/yakun/nook/MainActivity.kt) 执行 | D1–D3 |
| 屏幕保护 | [ProtectionSettings](../android/app/src/main/java/com/yakun/nook/ProtectionSettings.kt) 定义设置，[ScreenProtection](../android/app/src/main/java/com/yakun/nook/ScreenProtection.kt) 计时与恢复，[WindowBrightness](../android/app/src/main/java/com/yakun/nook/WindowBrightness.kt) 换算窗口亮度，[PixelShift](../android/app/src/main/java/com/yakun/nook/ui/PixelShift.kt) 限制偏移 | B6、D6 |
| 本机充电 | [ChargeControlService](../android/app/src/main/java/com/yakun/nook/ChargeControlService.kt) 管理阈值和验证周期，[ChargeDevice](../android/app/src/main/java/com/yakun/nook/ChargeDevice.kt) 与 [ChargeGuard](../android/app/src/main/java/com/yakun/nook/ChargeGuard.kt) 调用[守护脚本](../android/app/src/main/res/raw/charge_guard.sh)识别、停充与恢复 | D4、D5 |

## 验收现状

**截至 2026-12-20**，整体验收部分通过。按[验收规范](ACCEPTANCE.md)优先补验双 USB 物理拔插、屏幕联动和跨平台运行。详细证据见各模块链接。

| 模块与验收编号 | 已验证范围 | 主要待补验项 |
| --- | --- | --- |
| [主机与通信](../.agents/notes/proposed/host-efficiency.md#验收记录) · A3、A5、E2 | Mac mini 与 Android 8.1 平板完成 v4 单、双通道各 30 分钟对照 | Windows 与 Linux 原生环境复测 v4、真实网络切换与恢复 |
| [多屏与授权](../.agents/notes/proposed/multi-display.md#双屏实机补验) · A2、C1–C3 | v4 下平板 USB 和 Wi-Fi、小米 14 Wi-Fi 同时在线，验证逻辑切换 | 双 USB 拔插、逐台撤销、两台独立主机间切换 |
| [订阅与用量](../.agents/notes/proposed/usage-sources.md#双屏选择和分项展示) · A4、C2 | v4 双屏独立选择订阅，显示两组分项，共享关闭与恢复 | 两个服务商账本独立重算、单接口故障、跨主机隔离 |
| [看板与编排](../.agents/notes/proposed/android-widgets.md#验收记录) · A1、B1–B5 | 两机主题、模板、组件编辑与冷启动恢复，小米 14 缩窗分页 | 更多尺寸、双屏分别保存布局、跨主机组件筛选 |
| [分栏设置](../.agents/notes/proposed/android-charging.md#第一阶段实施记录) · A1、B1、B2 | 平板常规、紧凑双栏与单栏返回，小米 14 挖孔与手势返回 | 长内容滚动、主机增删和授权变化 |
| [屏幕联动](../.agents/notes/proposed/android-screen-protection.md#真机验收) · D1–D3 | 仅核对两机手动息屏与唤醒时的应用状态 | 主机事件触发、切换后的控制权、整夜待机 |
| [通用充电管理](../.agents/notes/proposed/android-charging-compatibility.md#实施与验收记录) · D4、D5 | Pad 当前安装第六版 R8 Release `21e487bb…`，同签覆盖成功并完成延迟 `Cmd discharging` 异步首停、关闭后恢复。小米 14 当前安装第七版 `Good|Cool` 修复包 R8 Release `b64bc7…`，同签覆盖保留数据并完成 qcom 首验、65% 暂停与关闭恢复。两机 Debug、Release、lint 均 0 errors、8 warnings，证书一致 | 两机下限复充和完整自然周期仍未完成。其余接口、升级矩阵和完整恢复分别补验 |
| [屏幕保护](../.agents/notes/proposed/android-screen-protection.md#真机验收) · B6、D6 | 两机正式包验证 30 秒偏移、5 分钟调暗及 30 分钟连续运行 | 其他等待档、跨主机、授权异常与调暗中断 |
| [桌面与命令行](../.agents/notes/proposed/desktop-management.md#macos-空闲短测) · E1、E2 | macOS 桌面窗口可见与隐藏时的空闲短测 | 在线开销、托盘退出、跨平台启动与驻留、无桌面运行 |

**历史证据**　Windows x64 曾完成两入口 Native AOT 发布及小米 14 USB 联调，分别见 [v2 多屏](../.agents/notes/proposed/multi-display.md#windows-历史记录协议-v2)、[v3 共享](../.agents/notes/proposed/usage-sources.md#windows-历史记录协议-v3)与 [v3 桌面管理](../.agents/notes/proposed/desktop-management.md#windows-历史记录协议-v3)。Linux x64 仅有目标编译记录。这些结果不能证明 v4 已在相应平台实机通过。

**已收尾 · 未采纳**　[Android 渲染性能试验](../.agents/notes/proposed/android-render-performance.md)保留双机测量与筛选依据，未合入候选，不列入待办。

## 版本规划

阶段号表示功能范围，不代表已发布的版本。v0.2 覆盖多屏授权和多订阅，v0.3 覆盖横屏模板，v0.4 覆盖本机自由编排，v0.5 覆盖桌面管理和共享设置。充电管理与屏幕保护未排定发布版本。

跨电脑绑定单个组件、集中管理多屏与同步主题、第三方组件扩展仍在评估。决策和归档遵循[工程入口](../AGENTS.md#规划与决策记录)。
