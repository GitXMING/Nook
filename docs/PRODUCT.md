# Nook 产品与技术决策

Nook 让用户在桌边一眼看清电脑的负载、连接状态和数据是否仍在更新。一台电脑可同时连接多块 Android 屏幕，每块屏幕也能切换已配对的电脑。手机和平板共用横屏看板。

[使用说明](../README.md) · [开发路线](DEVELOPMENT.md) · [界面规范](../DESIGN.md) · [验收规范](ACCEPTANCE.md) · [通信协议](PROTOCOL.md)

## 产品方向

```mermaid
flowchart LR
    M["电脑端 · 设备、数据源、设置"] --> C["Nook.Core · 采集与授权"]
    C -->|"WebSocket over TLS"| A["平板 · 系统监控"]
    C -->|"WebSocket over TLS"| B["旧手机 · 订阅额度"]
    C -->|"WebSocket over TLS"| D["旧手机 · 今日用量"]
```

**多屏看板**　电脑统一采集，逐台授权。每块屏幕独立选择电脑、布局、主题和联动方式。组件共用连接和采集结果，改变排版不增加上游查询。

**手机和平板只做横屏**　看板、配对和设置按[可用宽高和系统字号](../DESIGN.md#横屏适配)调整布局。小屏优先显示当前值和连接状态，宽屏展开曲线，空间充足时并排展示多个订阅。

## 产品范围

以下为当前实现。后续方向见[版本规划](DEVELOPMENT.md#版本规划)，实机覆盖和待验项见[验收现状](DEVELOPMENT.md#验收现状)。

- Android 使用原生应用，macOS、Windows 和 Linux 共用一套 .NET 主机端。电脑端在管理窗口或命令行逐台确认配对、改名或撤销授权，托盘也可确认或拒绝配对。
- 每块屏幕一次看一台电脑，左右滑动切换。开启[联动](#多主机双通道与亮灭屏)后，前台应用可跟随选中电脑息屏，即使 USB 线接在另一台电脑上。
- 多台设备可以同时通过 USB 接入，也能与 Wi-Fi 设备混用。每块屏幕独立选择通道，优先使用 USB。拔线后有可用的 Wi-Fi 通道即可接续，插回后自动转回 USB。切换通道不改变选中的电脑。
- 每台电脑都可以从本机 Magpie 共享[订阅额度与今日用量](#订阅额度与今日用量)。默认关闭。电脑用户分别决定是否共享今日总量、服务商分项，以及哪些订阅的额度。
- 每块屏幕只保存[一套布局](#模板与自定义布局)和一个主题。切换电脑只换数据，时钟、电量和充电状态始终来自 Android 本机。
- [屏幕保护](#屏幕保护)默认开启像素偏移，可单独开启闲时调暗。两项都能在没有 Root 授权时使用。
- [本机充电管理](#本机充电管理)默认关闭，仅在适配设备上经用户授予 Root 权限后控制充电上下限。普通看板无需 Root。主机端和网络协议没有充电控制、远程命令执行或无线调试入口。

## 运行环境

显示端最低支持 Android 8.1（API 27），以 1280 × 800 横屏为布局基准。主机和连接要求见[运行条件](../README.md#运行条件)。

[充电管理](#本机充电管理)和[手动亮度下的窗口调暗](#屏幕保护)各自检查下列设备和系统版本。充电还须通过[守护程序](../android/app/src/main/res/raw/charge_guard.sh)的平台、内核、厂商固件指纹和驱动状态检查。窗口调暗单独核对能否静默读取亮度。

| 设备与系统 | [充电管理](../android/app/src/main/java/com/yakun/nook/ChargeDevice.kt)的适配与供电条件 | [窗口调暗](../android/app/src/main/java/com/yakun/nook/WindowBrightness.kt)的静默读取条件 |
| --- | --- | --- |
| 联发科平板 · API 27，`phhgsi_arm64_a`，主板 `k55v1_64`，硬件 `mt6755`，版本 `190728` | `mt6755`、内核 `3.18.79`、T03S 厂商固件，USB 或 AC 在线 | `/sbin/su` 指向 `/sbin/magisk`，Magisk 守护进程版本为 `31.1:MAGISK:R` |
| 小米 14 · API 36，`houji`，版本 `OS3.0.307.0.WNCCNXM` | `pineapple`、内核 `6.1.138-android14-11-g0c3d559bcd85-ab14529422`、对应小米固件，USB 在线 | KernelSU Next 管理器 `v3.4.2`，Nook 可执行虚拟 `/system/bin/su`，同名实体文件不存在 |

## 技术栈

[HostConnections](../android/app/src/main/java/com/yakun/nook/connection/HostConnections.kt) 为每台已配对电脑维护一份最近 60 秒的历史。USB 和 Wi-Fi 按原有接管规则写入，同一采样时间只保留一次。看板按生命周期订阅当前电脑的读数，普通采样只更新数字和曲线。连接状态、离线时最后一次读数的时间、共享摘要和设置变化仍通过 `DashboardState` 通知界面。

| 部分 | 技术选型 | 取舍 |
| --- | --- | --- |
| 平板 | Kotlin、Jetpack Compose、Material 3、`NookTheme`，`minSdk 27` | 单台直接渲染，多台用 [HorizontalPager](https://developer.android.com/develop/ui/compose/layouts/pager) 按主机翻页，用 [Canvas](https://developer.android.com/develop/ui/compose/graphics/draw/overview) 画短时曲线。通过系统窗口控制实现沉浸式全屏。 |
| 状态与网络 | AndroidX ViewModel、Coroutines、StateFlow、OkHttp WebSocket | 按主机保存最新快照，指标、连接、额度独立更新。连接归应用管理，页面重建不重复连接。 |
| Android 本地 | DataStore、Android Keystore | 保存布局、主题、屏幕保护设置、已配对主机、上次选择的主机及各主机的用量展示选择。配对密钥由 Keystore 保护。曲线只保留在内存。 |
| 主机核心 | .NET 11、C#、[Native AOT](https://learn.microsoft.com/dotnet/core/deploying/native-aot/)、Kestrel | `Nook.Core` 负责采样、Magpie、配对、传输和屏幕事件。`System.Text.Json` 源生成协议帧，外部摘要按所需字段读取。 |
| 桌面入口 | Avalonia 12.2.1、[TrayIcon 和 NativeMenu](https://docs.avaloniaui.net/controls/navigation/trayicon) | `Nook.Desktop` 提供托盘状态、逐台管理、Magpie 共享和 USB 控制。无托盘的图形环境提供管理窗口。 |
| 命令行入口 | `Nook.Agent`，不引用图形库 | 支持无桌面运行，当前系统用户可在本地查看状态、管理设备、调整共享范围和控制 USB 转发。两种入口共享身份和配置，同一用户一次运行一个主机端。 |
| 传输 | 版本化 JSON、[WebSocket over TLS](https://learn.microsoft.com/aspnet/core/fundamentals/native-aot?view=aspnetcore-11.0) | USB 通过 [ADB 反向端口转发](https://developer.android.com/develop/ui/views/layout/webapps/access-local-server) 连接主机，Wi-Fi 使用 [DNS-SD](https://www.nuget.org/packages/Haukcode.Mdns/1.1.24) 发现同一局域网内的服务。两路共用设备身份和授权。 |

`android/`、`host/` 和 `docs/` 分别包含平板端、主机端和文档。数据在本地网络传输，无需云端账号或独立中转服务。桌面托盘只用 Avalonia 原生菜单，不引入其他控件库。

## 界面与主题

### 首版视觉基准

以下两张是首版 Mac mini 页的 1280 × 800 参考图，点击可看原图。图中读数仅供排版。实际内容取决于所选电脑的[共享范围](#订阅额度与今日用量)，布局细节见[界面规范](../DESIGN.md)。数字、图表与控件使用 Compose 实时绘制。

| 暗夜 · Midnight（默认） | 暮色 · Twilight |
| --- | --- |
| [![暗夜主题，黑底薄荷绿曲线与分段额度条](images/nook-midnight.png)](images/nook-midnight.png) | [![暮色主题，蓝色山景与暖色连续额度条](images/nook-twilight.png)](images/nook-twilight.png) |
| 黑色底，白色主数字，细线分隔。CPU、内存、下载用薄荷绿，上传用淡紫。额度用薄荷绿分段条。 | 静态暮蓝山景，山脊和弯月靠下，文字留在暗色区域。CPU 和内存用冰蓝，下载用淡紫，上传用杏色。额度用暖色连续条。 |

### 分栏设置

在看板或未配对时的「添加电脑」页点顶栏设置图标，打开[分栏设置](../DESIGN.md#分栏设置)。左栏「看板」下有「外观」「看板布局」「屏幕保护」，「连接与设备」下有「电脑管理」「屏幕联动」「充电管理」。右栏默认显示「外观」。常规横屏可按分类和设置项名称搜索，点结果打开对应分类并恢复完整目录。

切换分类或主题保留连接和曲线。移除电脑或电脑端撤销授权时保留当前分类。没有已配对电脑时仍可查看「看板布局」，提示「请先添加电脑」，禁用模板切换和编辑。左上角和系统返回先关闭弹窗、菜单或搜索，单栏详情先回分类。退出设置时有电脑回看板，无电脑回「添加电脑」。

### 主题切换

1. 首次启动默认「暗夜」`midnight`。「设置 → 外观」显示两套主题的缩略图、名称和选中状态。
2. 点选后立即应用到首页、设置和所有主机页面。主题偏好只保存稳定标识 `midnight` 或 `twilight`。冷启动先读取 DataStore，再展示所选主题，避免先闪过暗夜。
3. 切换时保留当前页、主机、连接、曲线历史和 Magpie 摘要。换主题不触发重连、数据请求或亮灭屏。
4. 主题由用户手动选择，切换主机时沿用平板的当前主题。

在应用根部使用 `NookTheme`，用 Material 3 的 `MaterialTheme` 管理通用颜色、字体和形状，通过 `CompositionLocal` 提供背景、图标、曲线、填充、端点和额度条样式。采样与连接逻辑独立于主题。新增同类主题时，补齐样式和预览资源并注册到主题列表即可，无需复制页面或更改主机端协议。

### 模板与自定义布局

首次配对后显示「综合看板」。在「设置 → 看板布局」切换模板。长按看板空白处或点该页的「编辑布局」开始编排。

| 布局 | 当前电脑可见的内容 |
| --- | --- |
| 综合看板 | CPU、内存和双向网速。收到 AI 摘要后增加用量区，未共享时机器指标铺满整宽。已启用但读取失败时保留相应区域 |
| 系统监控 | 始终显示三项机器指标，不展示 AI 摘要 |
| AI 用量 | 全宽展示已共享的额度、用量和调用次数。首份快照前提示等待，收到快照但未共享时明确提示。采集中、读取失败和无数据分别显示 |
| 自定义 | 按保存的网格显示组件。切换电脑或收窄共享范围时保留位置和筛选条件，缺少相应数据的组件显示状态，不借用其他电脑的读数 |

[编辑器](../android/app/src/main/java/com/yakun/nook/ui/BoardEditor.kt)支持增删、移动和缩放。点按[组件](../android/app/src/main/java/com/yakun/nook/ui/TileContent.kt)可配置网速方向、额度或用量。额度按服务商、订阅、窗口逐级选择。自动选择优先沿用这台电脑选中的订阅，其次取筛选范围内的第一项。指定订阅或窗口后，缺失时提示不可用。Token 和调用次数可看总量或指定服务商，不能归到某个订阅。

看板和编辑器使用同一画布、组件和分页。进入编辑后仅替换顶栏、叠加网格和操作框。编辑期间读数继续刷新，组件集合保持稳定。添加组件只用空位，配置、移除、移动或缩放只影响选中的组件。

每块屏幕只保留当前模板或一份自定义布局。选择模板或确认实际改动时，[DashboardViewModel.saveLayout](../android/app/src/main/java/com/yakun/nook/DashboardViewModel.kt) 将布局写入本机 DataStore 的 `board_layout`。未修改、改回原样、取消或返回都不写入。首次修改模板时保留模板的边距、分栏和高度。改用模板会先要求确认替换已有的自定义布局。窗口或字号变化时，按原网格分页显示，临时可见范围不写入布局。

### 首页与交互

- **顶栏**保留当前主机、连接状态和设置入口。空间允许时显示通道、分页位置、品牌、本机时间、电量和充电状态。点主机名或横滑切换电脑，编辑时暂停横滑切换。
- **机器指标**突出 CPU、内存和网速当前值，收发方向和单位分开标明。小组件优先显示读数，空间足够时显示曲线。
- **AI 面板**由 [QuotaPanel 和 Today](../android/app/src/main/java/com/yakun/nook/ui/AiPanel.kt) 展示所选电脑允许共享的内容。每屏按主机记住订阅选择，空间充足时可并排看两个订阅。点订阅名切换，同服务商多账号仅在菜单中用匿名编号区分。首页优先显示剩余额度、重置时间和今日总量。点「明细」打开[横屏明细页](../android/app/src/main/java/com/yakun/nook/ui/AiDetails.kt)，核对来源、账号编号、额度窗口、精确总量和各服务商分项。切换订阅不改变全机总量。自定义组件仍可按服务商筛选。
- **共同规则**使用系统字体和等宽数字，异常状态同时给出文字提示。点击区域至少 48 dp，首页无需纵向滚动。启动、重新获得窗口焦点和系统导航栏恢复后均进入沉浸模式，边缘上滑临时显示三键。暮色的背景单独加载，指标刷新时不重复解码。
- **交互反馈**新设备从「添加电脑」开始。主机断开时保留最后读数，标明离线，空间足够时显示最后更新时间。Magpie 的额度或用量接口不可用时，分别提示对应区域。机器曲线不受影响。

### 屏幕保护

在「设置 → 屏幕保护」调整两项独立开关。设置只保存在本机，切换电脑时沿用。重开应用从原位和正常亮度开始。[设置](../android/app/src/main/java/com/yakun/nook/ProtectionSettings.kt)无效时停用对应功能，并提示用户重新开启。保存失败时保留上次有效值。

- **像素偏移**默认开启。[有横向留白的大号读数](../DESIGN.md#屏幕保护)每 30 秒独立移动 1 个物理像素，到边折返。按住、横滑或打开菜单时暂停，操作结束且翻页停稳后再等一个周期。进入编辑、离开看板、息屏或关闭偏移时归零。
- **闲时调暗**默认关闭。等待 5、15、30 或 60 分钟后调暗 20%、30%、50% 或 70%，默认等 30 分钟、降低 30%。普通看板在前台可交互时计时，离线也有效。数据刷新、重连、充电状态变化与像素偏移不重置计时。调暗后读数照常更新和移动。
- **手动亮度**　仅在符合[设备、系统与静默读取条件](#运行环境)时通过 `su` 尝试读取一次内屏亮度，每轮限时 3 秒。亮度稳定时，按实际下发值乘以剩余比例，换算为本窗口的一次亮度请求。只复用已有授权，不申请 Root，不依赖充电开关或授权记录，不写系统亮度或背光节点。
- **遮罩**　自动亮度或不符合静默条件时直接用黑色遮罩，不执行 `su`。读取失败、亮度过渡中或无法可靠降低时也用遮罩，本轮不重试。系统仍可自动调节亮度。调暗比例表示遮罩不透明度，不能据此推算背光降幅。
- **恢复**　触摸、鼠标或按键立即移除遮罩或将窗口亮度交还系统，第一次操作照常生效。离开看板、编辑、弹窗、失焦、退后台、息屏、切换亮度模式或在手动模式调整亮度时也恢复。回到可交互的看板后重新等待完整时长。自动亮度随光线变化不重置计时。

### 刷新与性能

[Agent.SampleAsync](../host/Nook.Core/Agent.cs) 按已认证通道数切换节奏。没有已认证通道时每 5 秒更新本机 CPU 和内存，显示采样时间，不枚举网卡、不轮询显示器、不编码看板状态。发现、配对、USB 跟踪、本机管理与已启用的 Magpie 查询独立运行。首次认证立即恢复每秒采样，重新建立差分与亮灭基线。后续加入或退出一条通道不重置其余屏幕。最后一条通道退出后回到空闲节奏。

macOS 在线时每秒按网卡名读新计数。地址变更、采集恢复或读取失败后重新枚举，另约每 5 秒复查一次，覆盖未触发地址通知的网卡状态变化。采样与绘制的性能测量方法见[验收规范](ACCEPTANCE.md#测量口径)。

| 数据 | 采样与呈现 |
| --- | --- |
| CPU | 看板在线时主机按 1 秒差分计算整机忙碌比例，范围 0–100%。首个采样周期无差值，先显示「采集中」。 |
| 内存 | macOS 使用匿名页、锁定页与压缩器实际占页，扣除可清除页。Windows 和 Linux 使用物理总量减去可用量。 |
| 上行和下行 | 对活动网络接口的字节计数做时间差分。切换接口或从睡眠恢复时重新建立基线，避免重复统计 VPN 隧道或出现虚假尖峰。 |
| 曲线 | 每台主机每条曲线只保留最近 60 秒。只更新有变化的区域，非当前页、熄屏后停止绘图，恢复时读取最新快照，不补画积压帧。 |
| Magpie | 启用或调整共享后先清除旧摘要，按新范围采集，之后每分钟读取一次。每轮最多各读一次额度缓存和请求汇总，所有屏幕共用。翻页、切换账号和机器指标刷新均不触发额外查询。 |

## 数据和控制边界

```mermaid
flowchart TD
    A["AgentMenu · 托盘"] --> C["Nook.Core · Agent"]
    W["ManagementWindow · 设备、数据源、设置"] --> C
    B["无桌面命令行"] --> C
    M["本机 Magpie"] -->|按共享范围读取| C
    H["PlatformMonitor 及平台采样"] --> C
    C --> S["NookServer"]
    S -->|USB 或局域网 WSS| P["HostConnections"]
    P --> V["DashboardViewModel"]
    V --> D["NookApp · 当前主机的看板"]
    V -->|授权且来自当前主机的新事件| F["MainActivity.applyScreenEvent"]
```

### 桌面管理

[AgentMenu](../host/Nook.Desktop/AgentMenu.cs) 用一个定时器刷新托盘和可见的[管理窗口](../host/Nook.Desktop/ManagementWindow.cs)。托盘显示连接摘要和待确认配对，可打开窗口、暂停或恢复 USB、退出。设备列表、改名和撤销放在窗口中。隐藏、重开窗口或切换页面均复用同一个 `Agent`。

有托盘时默认只驻留托盘，关窗隐藏。设置页可选择下次启动 Nook 时打开管理窗口，偏好单独保存在 [desktop.json](../host/Nook.Desktop/DesktopSettings.cs)，不修改操作系统的登录启动设置。没有托盘时始终显示管理窗口，关窗退出。命令行不加载桌面设置。USB 暂停只在本次运行生效。

### 多屏管理

电脑逐台核对配对码。每份授权都有独立的本机编号，同型号的设备也能区分。设备默认显示 Android 上报的型号，电脑端可以为它取名，例如「桌面左侧」。自定义名称最长 32 个 UTF-16 代码单元，仅在这台电脑上生效，清空后恢复型号。改名不改变凭据或通道。

[Agent.Status](../host/Nook.Core/Agent.cs) 分别统计已配对设备、在线设备和活动通道，另列待确认请求。一台设备同时使用 USB 和 Wi-Fi 时计为一台在线设备、两条通道。最后一条通道断开后保留配对。撤销授权只断开指定设备的全部通道，其他屏幕继续接收数据。详见[设备授权与撤销](PROTOCOL.md#设备授权与撤销)。

### USB 发现与转发

[UsbBridge](../host/Nook.Core/UsbBridge.cs) 通过 `adb track-devices --proto-text` 持续跟踪已授权的物理 USB 设备。主机按 ADB 传输编号逐台检查转发，并为安装了 Nook 的设备建立 `adb reverse`。已有设备连接时仍能发现新插入的设备。单台未安装应用或端口冲突时，其他设备继续处理。

转发就绪只代表 USB 通路可用，Nook 仍须核对配对码或凭据。暂停 USB 转发和退出时，只清理本实例建立且目标未变的转发，保留原有转发和 ADB 服务。暂停时若某台设备清理失败，主机仍拒绝 USB 连接。只要 ADB 仍在跟踪同一传输，再次执行 `usb-off` 或退出时会重试清理该设备。Wi-Fi 通过 mDNS 发现主机，无需开启无线调试。

### 多主机、双通道与亮灭屏

Android 与每台电脑独立配对，USB 和 Wi-Fi 对同一台电脑共用证书身份与授权。每台电脑的历史和事件归属分别判断。详见[通信协议](PROTOCOL.md)。

```mermaid
flowchart TD
    S["选择电脑，或连接情况变化"] --> Q{"选中主机的 USB 已认证且收到完整快照？"}
    Q -->|是| U["采用 USB 数据"]
    Q -->|否| W{"同一主机的 Wi-Fi 已认证且收到完整快照？"}
    W -->|是| L["采用 Wi-Fi 数据"]
    W -->|否| O["保留上次读数，标记离线，不关屏"]
    U --> E{"收到选中主机在当前通道发来的新屏幕事件？"}
    L --> E
    E -->|是| P{"已授权且处于可联动状态？"}
    P -->|前台有焦点，收到息屏| K["MainActivity · 锁屏后记录触发主机"]
    P -->|由同一主机联动锁屏，收到唤醒| R["MainActivity · 请求亮屏"]
    P -->|不满足| I
    E -->|否| I["保持本机亮灭状态"]
```

- **主机选择**在翻页停稳后生效，按主机标识记住选择。切换电脑不会触发锁屏，断线或休眠不自动跳页。
- **休眠提示**　显示端按电脑分别记录当前通道收到的有效 `screen` 事件。切换电脑时，仅当目标电脑在线且最近一次有效事件为 `awake: false` 才显示「已休眠」。离线时清除标记。首次采样和重连快照都不补发休眠状态。
- **通道切换**先验证新通道身份、取得完整快照，再按[机器时间和状态序号](PROTOCOL.md#快照口径)判断能否接管。机器读数超过 5 秒未更新就重连，心跳、共享变化和屏幕事件均不续期。丢弃旧连接迟到的消息。USB 只对实际连接的电脑生效。若数据线接在第一台电脑上，平板选中第二台电脑，第二台仍通过 Wi-Fi 传输，第一台的休眠事件没有联动权限。
- **事件时序**　[NookSocket](../android/app/src/main/java/com/yakun/nook/connection/NookSocket.kt) 在收帧时记录本机单调时间。[HostConnections](../android/app/src/main/java/com/yakun/nook/connection/HostConnections.kt) 切换通道或撤销配对时让已排队的旧事件失效。回到前台或切换电脑后，只允许此后收到的事件触发联动。
- **屏幕跟随**由 `PlatformMonitor` 识别显示器状态变化。macOS 使用 CoreGraphics，Windows 使用会话显示电源通知，Linux 在有相应能力时使用 X11 DPMS 或 GNOME Mutter。无显示器、接口不可用、初次采样均不生成亮灭事件。整机休眠可能来不及通知平板，断线不能推断为息屏。未收到的旧事件不补发。
- **本机授权**默认关闭。开启时仅申请[设备管理员锁屏策略](https://developer.android.com/reference/android/app/admin/DevicePolicyManager#lockNow())，由 Android 本机执行，运行时显示前台服务通知。离开应用暂停联动，关闭开关才撤销授权。
- **联动归属**　仅前台且持有窗口焦点时可以跟随息屏。联动锁屏后，[DashboardViewModel](../android/app/src/main/java/com/yakun/nook/DashboardViewModel.kt) 记录触发主机，允许同一台电脑的新事件唤醒。切换电脑、[用户离开](https://developer.android.com/reference/android/app/Activity#onUserLeaveHint())、撤权或[设备重新亮屏](https://developer.android.com/reference/android/content/Intent#ACTION_SCREEN_ON)时清除记录。手动锁屏不建立联动，设备仍遵守系统解锁要求。
- **无线待机**单独验证。Android 8.1 [Doze](https://developer.android.com/training/monitoring-device-state/doze-standby) 可能暂停网络。USB 下 ADB 手动唤醒不代表长时间待机后仍能无线唤醒。

### 本机充电管理

```mermaid
flowchart TD
    A["打开 Nook"] --> B{"上次开关开启或有待恢复记录？"}
    B -->|否| O["保持关闭，充电服务不调用 Root"]
    B -->|是| S["ChargeControlService 自动验证授权并核对本机状态"]
    S -->|缺少权限| P["显示授权入口，用户授权后自动继续"]
    P --> S
    S -->|处理完遗留记录| C{"用户仍启用管理？"}
    C -->|否| O
    C -->|是| M["按最新电量、供电和充电状态监控"]
    M -->|达到上限且正在充电| G["ChargeGuard 暂停充电"]
    G -->|达到下限或读数失效| R["解除本次限制，回到监控"]
    R --> M
    G -->|应用失联| H["守护尝试解除本次限制，保留用户的开启选择"]
    M -->|设置或通知关闭| O
    G -->|设置或通知关闭| D["关闭管理，解除本次限制"]
    D --> O
```

- **本机授权**　[充电管理](../android/app/src/main/java/com/yakun/nook/ui/ChargingSettings.kt)首行显示 Nook 自己的 Root 权限。首次申请时若需在管理器中授权，返回后自动核实。首次授权本身不打开管理，也不申请通知。关闭管理保留授权。只有历史记录时显示「上次已授权」，再次打开开关时验证实际权限。原本已开启但失去权限的设备在重新授权后自动继续。
- **启动与关闭**　Nook 不随系统开机启动。用户打开应用时，[服务](../android/app/src/main/java/com/yakun/nook/ChargeControlService.kt)按持久化的开关和阈值接续管理。关闭且无遗留限制时，充电服务不调用 Root。若仍有本次应解除的限制，关闭后只处理恢复，不重新监控。只有用户主动关闭才保存为关，设置开关和通知关闭共用一条路径。
- **上下限**　[ChargeLimits](../android/app/src/main/java/com/yakun/nook/ChargeState.kt)默认 40% 和 80%，开始范围 10%～85%，停止范围 20%～95%，步长 5 个百分点，至少相差 10 个百分点。首次打开管理或新进程接续时根据当前状态判断，处于区间内就保持系统控制。达到上限且正在充电时才暂停。暂停会消耗电池。此后回到看板或切换应用仍维持暂停，达到下限、读数失效或关闭时解除本次限制，是否实际充电由系统决定。
- **供电与恢复**　停充前按[机型与固件](#运行环境)复核供电、电池健康、电量、充电和驱动状态。未接电或系统自行停充时等待。小米 14 暂停后可能报告 USB 离线，仍按下限判断。应用失联时，[独立守护](../android/app/src/main/java/com/yakun/nook/ChargeGuard.kt)尝试解除本次限制，深睡可能延迟恢复。两者同时终止时，下次打开 Nook 再核对归属，归属不明时不写驱动。请勿同时使用其他限充工具。
- **通知与导航**　充电管理与屏幕联动各用自己的前台通知。Android 13 及以上仅在用户主动开启充电管理时按需[申请通知权限](https://developer.android.com/develop/ui/compose/notifications/notification-permission)，拒绝后仍可通过设置关闭。点通知正文直达充电管理，编辑布局或确认配对期间延后跳转。外部启动参数只影响导航，无法改变已有授权、开关或阈值。

### 订阅额度与今日用量

```mermaid
flowchart TD
    A["本机设置 · Agent.SetSharingAsync"] --> B{"UsageSharing.Enabled"}
    B -->|关闭| C["sharing.ai = null · 立即清空"]
    B -->|启用| D["Agent.UpdateUsageAsync → Magpie.ReadAsync"]
    D -->|已选订阅| E["quotas · 只保留获准账号的额度"]
    D -->|总量或服务商分项| F["usage/requests · 只保留获准的汇总"]
    E --> G{"本轮读取期间共享设置有变化？"}
    F --> G
    G -->|有| B
    G -->|无| H["NookServer.PublishUsage · 共享查询时间和变更组"]
```

共享范围保存在主机的 `sharing.json` 中，对这台电脑的所有已配对屏幕生效。只选某个订阅时，屏幕只收到该账号的额度。全机总量、服务商分项需分别开启，两者都可能涵盖未分享额度的账号。

可通过管理窗口的「数据源」页或[本机命令行](../README.md#本机管理)调整设置。`magpie list` 仅在电脑上列出可选账号，`magpie share` 用所列项目替换当前共享范围，`magpie off` 关闭共享并停止定时读取。管理窗口和 `status` 显示本轮查询完成时间及脱敏的失败原因。失败原因仅在本机可见，调整范围、关闭共享或采集恢复时清除。额度上游读数时间与本轮查询完成时间分别记录。

[Magpie 读取器](../host/Nook.Core/Magpie.cs)只取 `addr` 中的端口，固定访问 `127.0.0.1`，禁用代理和重定向。配置文件按以下顺序定位。

1. 设置了 `NOOK_MAGPIE_CONFIG` 时直接使用它指定的 `gateway.json`，适用于便携实例。必须提供完整绝对路径。
2. 否则，若 `XDG_CONFIG_HOME` 为绝对路径，使用其下的 `magpie/gateway.json`。Windows 也接受从当前驱动器根目录开始的路径。
3. 其余情况使用 `~/.config/magpie/gateway.json`。

| 内容 | Magpie 0.1.6618 的取数口径 |
| --- | --- |
| 订阅额度 | [额度缓存](https://github.com/yetone/magpie/blob/v0.1.6618/docs/reference.md#L3356-L3359) `GET /v1/magpie/quotas?kept=1&holds=0`。按 `provider` 区分服务商。用主机身份和 [pin](https://github.com/yetone/magpie/blob/v0.1.6618/internal/provider/quota_pin.go#L5-L26) 生成匿名账号编号，缺少稳定标识的账号不参与共享。各窗口独立显示，剩余百分比不相加。 |
| 今日总量 | [请求汇总](https://github.com/yetone/magpie/blob/v0.1.6618/docs/reference.md#L3588-L3596) `GET /v1/magpie/usage/requests?period=today&limit=1`。取响应顶层汇总，包含全部渠道、服务商和 Agent。`limit=1` 只限制明细行数。 |
| 服务商分项 | 从同一响应的 [`by.provider[]`](https://github.com/yetone/magpie/blob/v0.1.6618/internal/usageapi/usageapi.go#L575-L615) 取[按服务商分组](https://github.com/yetone/magpie/blob/v0.1.6618/internal/usage/ledger.go#L1202-L1228)的汇总。一个服务商可涵盖多个订阅，分项不能归到其中某个账号。 |

同一匿名编号的额度卡片合并展示。仅保留有实际百分比读数的窗口，排除重置后尚未重读的窗口，避免误报剩余 100%。纯文本、余额和无限额度不换算为百分比。各卡片的 `readAt` 一致时才显示额度读取时间，与 Nook 本轮查询时间 `checkedAt` 分开。

总量和分项均按 [allTokens](https://github.com/yetone/magpie/blob/v0.1.6618/internal/gui/assets/app.js#L19049) 计算 `input + output + cache_read + cache_write`。后两项合并为缓存，`reasoning` 已计入输出。调用次数取 `calls`，`total` 是明细条数。「今日」沿用所选电脑的 Magpie 账本和日界线。账本可能包含其他电脑同步的请求，各主机分开展示，避免重复计数。

完整状态只在认证后和主机名变化时发送。平时机器指标按秒发送，Magpie 每轮推送查询完成时间，仅替换变化的额度或用量组。某个接口不可用时，仅对应内容显示不可用。共享范围缩小时，立即清除原摘要，按新范围重新读取。只下发[协议列出的摘要字段](PROTOCOL.md#ai-摘要)，账号原名、`pin`、邮箱、密钥、会话、路径和请求明细留在电脑上。

## 权限与数据边界

- 同一台电脑的各块已授权屏幕使用同一份状态，每条通道从自己的首帧开始合并更新。授权管理由电脑端的本地用户发起，显示设备无法远程管理其他屏幕。外部消息不能拼接成系统命令。
- USB 调试限可信电脑使用。局域网直接连接 Nook 的加密服务，不需要开放网络 ADB。
- 屏幕联动需要单独的本地授权。没有显示器事件的主机仍可正常提供机器指标。连接中断不会触发关屏。
- 充电设置和恢复记录仅存于 Android 本机。切换主机、断网、停用屏幕联动均不改变充电策略。无旁路供电、开机自启或自定义命令入口。
