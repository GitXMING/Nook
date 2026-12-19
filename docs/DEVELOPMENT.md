# Nook 开发路线

[使用与构建](../README.md) · [产品与技术](PRODUCT.md) · [编码规范](CODING.md) · [验收规范](ACCEPTANCE.md) · [通信协议](PROTOCOL.md)

## 版本规划

```mermaid
flowchart TD
    A["v0.1 · 补实机证据，测主机基线"] --> B["v0.2 · 多屏独立授权、任意主机的 AI 摘要"]
    B --> C["v0.3 · 手机和平板横屏适配与看板模板"]
    C --> D["v0.4 · 自由编排与本机保存"]
    D --> E["v0.5 · 桌面管理与 Magpie 共享设置"]
    A --> F["主机轻量化 · 空闲开销与重复传输"]
    F --> G["按阶段复测 CPU、内存、流量和恢复时延"]
    B --> G
```

**当前进度 · 2026-12-16**　构建版本仍为 **v0.1.0**，两端使用[协议 v4](PROTOCOL.md)。已实现[多屏独立授权](../.agents/notes/proposed/multi-display.md#验收记录)、[多订阅用量](../.agents/notes/proposed/usage-sources.md#验收记录)、[横屏模板与组件编排](../.agents/notes/proposed/android-widgets.md#验收记录)和[桌面管理窗口](../.agents/notes/proposed/desktop-management.md#验收记录)。各提案内分别记录实测结果与待补验项，尚未全平台验收。

**最近交付**　[主机轻量化与 WebSocket 推送](../.agents/notes/proposed/host-efficiency.md#验收记录)已完成 v4 两端开发。Mac mini 与 Android 8.1 平板完成前后各 30 分钟对照，验收部分通过。测量结束后已将 v4 安装至 Mac 与平板，保留主机证书和原平板授权，开启 Magpie 两个订阅、总量与服务商分项。

**Android 看板更新**　[订阅面板与全屏用量明细](../.agents/notes/proposed/android-widgets.md#验收记录)已安装到平板与小米 14，两屏连接 Mac mini。已核对[双屏三通道](../.agents/notes/proposed/multi-display.md#双屏实机补验)、独立选择订阅、模板和主题、分项显示与逻辑切换。手机使用 Wi-Fi，未计为第二条 USB。两屏已覆盖安装[统一控件版本](../.agents/notes/proposed/android-widgets.md#2026-12-16--android-控件与主题)，模板、组件及弹窗选择使用同一套主题样式。

**下一步**　按[待补验](../.agents/notes/proposed/host-efficiency.md#待补验)优先补双 USB 实际拔插、联动和跨平台，再逐项补齐前四项提案。上述五份记录均留在 proposed。

**Android 设置 · 2026-12-18**　[第一阶段分栏设置](../.agents/notes/proposed/android-charging.md#第一阶段实施记录)独立验收部分通过，未发现阻塞问题。Android 8.1 平板已复验常规布局，并通过调整密度验证紧凑双栏和单栏返回。小米 14 实机已验证紧凑双栏、挖孔避让和手势返回。长内容滚动、主机增删与授权变化等仍待补验。

**本机充电管理 · 2026-12-19**　[第二阶段](../.agents/notes/proposed/android-charging.md#第二阶段实施记录)已接入独立 Root 授权、后台监控与停充守护，默认关闭。最新决定为设备重启后由用户打开 Nook，应用按上次开关和阈值自动接续，自动处理遗留限制和暂时的供电变化。关闭后保留授权与阈值。日常看板无需 Root，协议 v4 不变。[验收按版本和设备记录](../.agents/notes/proposed/android-charging.md#正式应用验收记录)。此前平板与小米 14 完成授权、停充、强停恢复及主动关闭短测。自动接续版通过 agy 静态复验。Android 8.1 平板 USB 短测已验证强停后重开自动接续、按最新电量和已保存阈值判断、主动关闭后重开保持关闭。小米 14 新版、整机重启、墙充 AC、完整周期、深睡和故障注入按 D4、D5 补验。未排定发布版本。

下表按[产品方向](PRODUCT.md#产品方向)安排工作次序，版本号用于讨论范围，不承诺发布日期。保留 WebSocket 长连接，主机轻量化贯穿各阶段。提案的维护和归档见[规划与决策记录](../AGENTS.md#规划与决策记录)。

| 阶段 | 计划交付 | 如何判断完成 |
| --- | --- | --- |
| v0.2 | [多屏独立授权](../.agents/notes/proposed/multi-display.md)与[多订阅用量](../.agents/notes/proposed/usage-sources.md)。先用现有管理入口支持逐台操作，解除 Mac mini 和 Codex 限制 | 同一电脑可同时服务多屏，撤销一台不影响另一台。切换电脑只看所选主机的摘要，服务商分项与总量口径清楚 |
| v0.3 | [手机与平板横屏适配](../.agents/notes/proposed/android-widgets.md)。只做横屏，按可用宽高和长宽比调整综合看板、系统监控、AI 用量三套模板 | 不同尺寸和比例下均可配对、看清读数和操作设置。首页无需纵向滚动。各屏独立选模板和联动方式，首次配对后无需编排 |
| v0.4 | [自由编排](../.agents/notes/proposed/android-widgets.md#自由编排)。每块屏幕只存一套布局，支持增删、移动、缩放和配置组件 | 各屏重启后保留自己的布局。切主机、换主题或临时重排不覆盖布局。越界、冲突不生效，重复使用同一指标不增加连接和采集次数 |
| v0.5 | [桌面管理窗口](../.agents/notes/proposed/desktop-management.md)与[统计数据源管理](../.agents/notes/proposed/usage-sources.md)。保留托盘和无桌面命令行 | 三页与本机命令行共用设备授权、USB 状态和 Magpie 共享范围。隐藏或重开窗口不重启服务。无托盘时提供可见窗口 |

**后续评估**　单个组件跨电脑绑定、集中管理屏幕矩阵与同步主题、第三方组件扩展。先验证多屏独立工作，再决定集中编排的操作权限和配置归属。未选定的统计工具不列作已支持的数据源。

### 主机轻量化与通信优化

- **空闲**　无已认证通道时保留每 5 秒一次的本机 CPU 和内存，停止看板编码和网速、亮灭检测。30 分钟观察到编码 1,800 → 0，平均单核占用 1.108% → 0.102%。
- **在线**　首帧完整，后续机器指标按秒、摘要按变化分发。双通道 TCP 下行减少 80.4%。单 USB 认证到首帧 410 → 57 ms，重新建立差分使首个有效 CPU 延后约 0.60 秒。未证实内存下降。详见[通信与恢复对照](../.agents/notes/proposed/host-efficiency.md#采样编码和通信)。
- **取舍**　保留双通道实时推送与 USB 优先。当前没有引入按组件订阅或备用降频，详见[实施记录](../.agents/notes/proposed/host-efficiency.md#取舍与实施)。

### 跨端改动的先后关系

v0.2 已实现独立授权、逐台管理和多路 USB。每次配对创建独立凭据，手机型号和本机别名只用于展示。缺设备或网络条件的项目按[待补验清单](../.agents/notes/proposed/multi-display.md#待补验)跟踪，继续推进可独立验证的提案。两端统一使用[协议 v4](PROTOCOL.md)。新通道先同步完整状态，再接收每秒的机器读数和按变化更新的 Magpie 摘要。涉及不兼容变更时同步替换两端读写入口，不给旧字段保留回退路径。

实施时同步复核[验收矩阵](ACCEPTANCE.md#验收矩阵)。v0.2 重点核对 A2、A4、C1–C3、E1、E2 的授权、通道与共享范围，v0.3–v0.4 复核 A1、B1–B5、C2、D1–D3 的布局和联动，v0.5 复核 E1、E2 的管理入口与生命周期。后续目标在各提案中，当前版本继续按现行契约验收。

## 近期优先事项

已记录 Apple Silicon Mac mini 与平板的早期联调，以及 Windows x64 主机与小米 14 的 USB 联调。Windows x64 两个入口已完成 Native AOT 发布，Linux x64 已通过目标编译。按[验证范围](../README.md#运行条件)继续补齐以下证据。

1. **验证跨平台启动与驻留**。在 Windows、Linux 和不同型号的 Mac 上分别发布、启动主机端，核对采样、配对、重连与退出。记录桌面版和无桌面版的差异。无图形环境需要能独立运行命令行版。
2. **验证多主机切换**。用两台独立主机核对翻页、通道选择和亮灭屏归属。分别测试真实拔插、仅 Wi-Fi 和双通道都不可用时的恢复。
3. **验证横屏交互**。按[尺寸与比例](ACCEPTANCE.md#手机与平板横屏适配)核对模板、组件编辑和临时重排。在相同设备和构建类型下比较稳定刷新、重排、翻页与切换主题的帧耗时和内存。
4. **验证长时间运行**。记录连续运行与息屏待机时的连接、内存和电量。区分未收到主机事件和收到事件后未执行联动，见 D3。

## 代码入口

| 变更方向 | 从哪里开始 | 对应验收 |
| --- | --- | --- |
| 主机采样与显示事件 | [PlatformMonitor](../host/Nook.Core/Platforms/PlatformMonitor.cs) 负责差分与事件，各系统接口在同级目录 | A3、D2、E2 |
| Magpie | [Magpie](../host/Nook.Core/Magpie.cs) 按[本机设置](../host/Nook.Core/UsageSharing.cs)读取订阅窗口和今日用量。[QuotaPanel 和 Today](../android/app/src/main/java/com/yakun/nook/ui/AiPanel.kt) 展示摘要 | A4 |
| 配对、USB 与 Wi-Fi | [NookServer](../host/Nook.Core/Network/NookServer.cs)、[UsbBridge](../host/Nook.Core/UsbBridge.cs)、[HostConnections](../android/app/src/main/java/com/yakun/nook/connection/HostConnections.kt) | A2、C1、C3 |
| 主机端生命周期 | [Agent](../host/Nook.Core/Agent.cs) 由 [桌面版](../host/Nook.Desktop/App.cs) 和 [命令行版](../host/Nook.Agent/Program.cs) 共用 | A1、A5、E1、E2 |
| 桌面管理 | [AgentMenu](../host/Nook.Desktop/AgentMenu.cs) 管理托盘与窗口生命周期，[ManagementWindow](../host/Nook.Desktop/ManagementWindow.cs) 展示设备、数据源和设置，[DesktopSettings](../host/Nook.Desktop/DesktopSettings.cs) 管理启动显示偏好 | E1、E2 |
| Android 显示与交互 | [DashboardViewModel](../android/app/src/main/java/com/yakun/nook/DashboardViewModel.kt) 管理当前选择，[NookApp](../android/app/src/main/java/com/yakun/nook/ui/NookApp.kt) 组织页面，[NookTheme](../android/app/src/main/java/com/yakun/nook/ui/NookTheme.kt) 提供样式 | B1、B2、C2、D1 |
| 本机充电管理 | [ChargeControlService](../android/app/src/main/java/com/yakun/nook/ChargeControlService.kt) 负责阈值判断、状态和持久化，[ChargeDevice](../android/app/src/main/java/com/yakun/nook/ChargeDevice.kt) 识别适配，[ChargeGuard](../android/app/src/main/java/com/yakun/nook/ChargeGuard.kt) 执行单次停充和恢复 | D4、D5 |
| 看板布局 | [BoardLayout](../android/app/src/main/java/com/yakun/nook/BoardLayout.kt) 负责模板展开、网格占用和布局校验，[BoardScreen](../android/app/src/main/java/com/yakun/nook/ui/BoardEditor.kt) 统一显示、编辑与分页。选择模板或确认实际改动时由 `DashboardViewModel.saveLayout` 写入本机 | B3–B5、C2 |

## 提交改动

- 先确定用户能观察到的变化，找出同一状态的所有读写入口。优先复用现有实现。
- 修改通信字段时同步更新两端模型、解析逻辑、展示和协议文档。修改主题时核对[界面规范](../DESIGN.md)中的两套主题。
- 说明受影响的系统、构建方式和已完成的验收项。目标编译、原生发布与真机运行分别记录，未覆盖的环境明确标出。
- 公开问题和变更说明使用脱敏数据。分享设备日志前移除账号、密钥、比对码、设备序列号、绝对路径和请求明细。
