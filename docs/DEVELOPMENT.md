# Nook 开发路线

[使用与构建](../README.md) · [产品与技术](PRODUCT.md) · [编码规范](CODING.md) · [验收规范](ACCEPTANCE.md) · [通信协议](PROTOCOL.md)

## 代码入口

| 变更方向 | 从哪里开始 | 对应验收 |
| --- | --- | --- |
| 主机采样与显示事件 | [PlatformMonitor](../host/Nook.Core/Platforms/PlatformMonitor.cs) 负责差分与事件，各系统接口在同级目录 | A3、D2、E2 |
| Magpie | [Magpie](../host/Nook.Core/Magpie.cs) 读取订阅窗口和今日用量。平板的 [CodexPanel](../android/app/src/main/java/com/yakun/nook/ui/CodexPanel.kt) 展示摘要 | A4 |
| 配对、USB 与 Wi-Fi | [NookServer](../host/Nook.Core/Network/NookServer.cs)、[UsbBridge](../host/Nook.Core/UsbBridge.cs)、[HostConnections](../android/app/src/main/java/com/yakun/nook/connection/HostConnections.kt) | A2、C1、C3 |
| 主机端生命周期 | [Agent](../host/Nook.Core/Agent.cs) 由 [桌面版](../host/Nook.Desktop/App.cs) 和 [命令行版](../host/Nook.Agent/Program.cs) 共用 | A1、A5、E1、E2 |
| 平板显示与交互 | [DashboardViewModel](../android/app/src/main/java/com/yakun/nook/DashboardViewModel.kt) 管理当前选择，[NookApp](../android/app/src/main/java/com/yakun/nook/ui/NookApp.kt) 组织页面，[NookTheme](../android/app/src/main/java/com/yakun/nook/ui/NookTheme.kt) 提供样式 | B1、B2、C2、D1 |

## 近期优先事项

1. **验证跨平台启动与驻留**。在 Windows、Linux 和不同型号的 Mac 上分别发布、启动主机端，核对采样、配对、重连与退出。记录桌面版和无桌面版的差异。无图形环境需要能独立运行命令行版。
2. **验证多主机切换**。用两台独立主机核对翻页、通道选择和亮灭屏归属。分别测试真实拔插、仅 Wi-Fi 和双通道都不可用时的恢复。
3. **优化平板交互**。在相同设备和构建类型下分别测量每秒刷新、翻页和切换主题。对照帧耗时和内存变化，确认优化没有破坏 60 秒曲线和断线提示。
4. **验证长时间运行**。记录连续运行与息屏待机时的连接、内存和电量。区分未收到主机事件和收到事件后未执行联动，见 D3。

## 提交改动

- 先确定用户能观察到的变化，找出同一状态的所有读写入口。优先复用现有实现。
- 修改通信字段时同步更新两端模型、解析逻辑、展示和协议文档。修改主题时核对[界面规范](../DESIGN.md)中的两套主题。
- 说明受影响的系统、构建方式和已完成的验收项。目标编译、原生发布与真机运行分别记录，未覆盖的环境明确标出。
- 公开问题和变更说明使用脱敏数据。分享设备日志前移除账号、密钥、比对码、设备序列号、绝对路径和请求明细。
