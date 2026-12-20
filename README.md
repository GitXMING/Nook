<h1 align="center">
  <img src="host/Nook.Desktop/Assets/Application.png" alt="" width="42" align="absmiddle" style="width: 1.3em; vertical-align: middle;" />
  <span style="vertical-align: middle;">Nook · 一隅</span>
</h1>

<p align="center">
  <strong>把 Android 手机或平板变成电脑的实时状态看板</strong>
</p>

<p align="center">
  每张书桌，都有一个属于自己的角落。<br />
  Nook 让一块闲置的屏幕重新亮起，安静地展示电脑的每一次脉动。<br />
  <em>需要时，抬眼可见。专注时，悄然相伴。</em>
</p>

<p align="center">
  <a href="#运行条件"><img src="https://img.shields.io/badge/Android-8.1%2B-20845D?logo=android&amp;logoColor=white" alt="Android 8.1 及以上" /></a>
  <a href="#主机"><img src="https://img.shields.io/badge/.NET-11-512BD4?logo=dotnet&amp;logoColor=white" alt=".NET 11" /></a>
  <a href="#主机"><img src="https://img.shields.io/badge/Native_AOT-Enabled-0EA5E9" alt="已启用 Native AOT" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-22A06B" alt="MIT 许可证" /></a>
</p>

<p align="center">
  <a href="#快速开始">快速开始</a> · <a href="#看板一览">看板一览</a> · <a href="#本机管理">本机管理</a> · <a href="#从源码构建">从源码构建</a> · <a href="#参与开发">参与开发</a>
</p>

| 暗夜 · Midnight | 暮色 · Twilight |
| :---: | :---: |
| [![暗夜主题，深色背景上的薄荷绿曲线与分段额度条](docs/images/nook-midnight.png)](docs/images/nook-midnight.png) | [![暮色主题，山脊与弯月上方的冰蓝曲线与暖色额度条](docs/images/nook-twilight.png)](docs/images/nook-twilight.png) |

<p align="center"><sub>Mac mini 主题参考图 · 点击查看原图，读数仅作示例</sub></p>

编译时，风扇响了几秒又安静下来。刚才 CPU 占用有多高？不用切出编辑器，往桌边看一眼，那段曲线还在。看板在线时，Nook 每秒更新一次，用曲线记录**最近 60 秒**的 CPU 占用、内存用量和上下行网速。

## 快速开始

第一次使用，建议让手机或平板与电脑接入**同一局域网**，并允许电脑上的 Nook 访问本地网络。这样无需数据线、ADB 或云端账号。也可以直接用 [USB 数据线连接](#运行条件)。

1. **启动 Nook**　按[构建说明](#从源码构建)在手机或平板上安装应用，横放设备并打开 Nook。在电脑上启动桌面版 `Nook` 或命令行版 `nook-agent`。
2. **选择电脑**　首次打开看板会进入「添加电脑」。在列表中找到你的电脑，点「配对」。
3. **在电脑上确认**　核对两端显示的 8 位比对码。确认一致后，在托盘菜单或管理窗口点「确认配对」。命令行用户可在[本机终端](#本机管理)完成确认。

配对成功后，看板会自动显示这台电脑的状态。**一台电脑可以同时连接多块屏幕**，每块屏幕也可以添加多台电脑。逐台核对比对码即可添加新屏幕，已配对的设备继续接收数据。

## 看板一览

点顶栏的「设置」，在左栏选分类，右栏查看或修改设置。空间充足时可搜索分类和设置项。窄窗下先选分类，点「返回」回到分类列表。

- **切换电脑**　在「设置 → 电脑管理 → 添加电脑」里配对另一台电脑。左右滑动看板，或点顶栏的电脑名切换。每台电脑都有自己的曲线，断线后仍能看到上次读数和更新时间。
- **拔线后继续看**　连接同一台电脑时，Nook 优先使用 USB。拔线后，只要局域网连接可用，Wi-Fi 就会自动接续。当前选中的电脑保持不变，也无需重新配对。
- **挑选主题**　默认的「暗夜」用薄荷绿勾勒曲线，「暮色」把山脊和弯月留在屏幕下方。在「设置 → 外观」中切换，已有曲线会保留。
- **选择看板**　在「设置 → 看板布局」切换「综合看板」「系统监控」或「AI 用量」。让平板常驻系统曲线，横放的手机只看订阅额度，两块屏可以连同一台电脑。
- **屏幕保护**　大号读数默认每 30 秒在留白内横移 1 个像素。想让看板在无人操作时变暗，可在「设置 → 屏幕保护」开启[闲时调暗](docs/PRODUCT.md#屏幕保护)。默认等待 30 分钟、调暗 30%。看板照常更新，第一次触摸就恢复亮度，点按或滑动也照常生效。
- **屏幕联动**　在「设置 → 屏幕联动」开启「跟随选中的电脑亮灭屏」。默认关闭，开启时需授予系统锁屏权限。看板在前台时可跟随当前电脑息屏，之后只有这台电脑能[联动唤醒](docs/PRODUCT.md#多主机双通道与亮灭屏)。切到其他应用会暂停联动，断线不会关屏。关闭开关会撤销权限。
- **充电管理**　在「设置 → 充电管理」查看本机电量和充电状态。可选的[自动控制](#本机充电管理)默认关闭。

### 本机充电管理

自动控制需要 Root 权限和[可验证的有线充电接口](docs/PRODUCT.md#本机充电管理)。Nook 按本机接口判断兼容性。没有可用接口时仍能查看电量和充电状态。**请勿同时使用其他限充工具。**

1. 在「设置 → 充电管理」点「申请授权」。若打开 KernelSU Next 或 Magisk，在「超级用户」中允许 Nook，返回后会自动检查。仅授权不会停充。
2. 接上充电线，阅读开关说明后打开「自动控制充电」。首次验证会短暂停充再恢复，部分接口随正常充放电周期验证。若从旧版升级时开关已开，按提示点「重新检查」和「继续验证」。
3. 默认充至 80% 暂停，降至 40% 交还系统控制。是否立即复充由系统决定。可在设置或通知中关闭管理，阈值和 Root 授权会保留。

离开看板、息屏或切换电脑不影响管理。**设备重启后需手动打开 Nook**，已验证的接口会重新核对。应用意外退出时，独立守护会尝试解除限制，深睡可能延迟恢复。若重开后仍提示未恢复，请检查系统充电状态和授权，点「重试恢复」。

### 编排自己的看板

长按看板空白处，或点「设置 → 看板布局 → 编辑布局」。添加 CPU、内存、网速、订阅额度、今日 Token、调用次数、时钟或电量。点按组件可调整内容或移除。例如，放两个网速组件，分别看上传和下载。

进入编辑后，原看板上会出现网格和组件边框。拖动组件改变位置，拖动右边、下边或右下角调整大小。位置冲突时会标红，松手回到原位。看板已满时，先缩小或移除一个组件再添加。

点「完成」只保存你的改动，其他组件保持原位和大小。没改动就点「完成」，仍沿用原来的模板或布局。点「取消」或返回可放弃本次编辑。

**每块屏幕只保存一套布局。** 切换电脑只换数据，切换主题也不会打乱位置。重新选择模板会在确认后替换自定义布局。

### 在看板上查看 AI 用量

在运行 Magpie 的电脑上打开「管理窗口 → 数据源 → 配置共享」，分别选择今日总量、服务商分项或具体订阅的剩余额度。**默认关闭共享**。启用后，这台电脑的所有已配对屏幕都能看到选中的项目。只勾选一个订阅就只共享它的额度。

看板跟随选中的电脑。点订阅名可以切换额度，同名订阅在菜单中用匿名编号区分。今日总量达到一万后用万或亿显示，保留两位小数。点「明细」可对照所有订阅窗口、精确用量和服务商分项。[今日总用量](docs/PRODUCT.md#订阅额度与今日用量)覆盖这台电脑 Magpie 账本中的所有渠道、服务商和 Agent，包含缓存读写。切换订阅不会改变总量，服务商分项也不能归到某个账号。

未开启共享时，综合看板让机器指标铺满屏幕。AI 用量模板和自定义组件会保留位置并提示未共享。已开启但暂时读不到数据时，对应区域提示不可用，CPU、内存和网速照常更新。

## 运行条件

| 设备或连接方式 | 要求 |
| --- | --- |
| 手机或平板 | Android 8.1（API 27）或更高版本，横屏使用。看板和屏幕保护无需 Root。[自动控制充电](#本机充电管理)需要 Root 和兼容接口 |
| 电脑 | macOS、Windows 或 Linux。桌面版提供托盘菜单，Linux 桌面缺少托盘时可用管理窗口。无图形界面时使用 `nook-agent` |
| 局域网 | 两端接入同一可信局域网，允许 Nook 访问本地网络 |
| USB | 电脑安装支持 `adb track-devices --proto-text` 的 [Android SDK Platform Tools](https://developer.android.com/tools/releases/platform-tools)。每台显示设备通过数据线连接，开启 USB 调试，只授权可信电脑 |

**闲时调暗**　手动亮度下，符合[窗口调暗条件](docs/PRODUCT.md#屏幕保护)时可静默复用已有 Root 授权，只调暗 Nook 窗口。自动亮度或不满足条件时用黑色遮罩。无需开启充电管理，不申请 Root 或更改系统亮度。

各平台的构建、实机覆盖和待验项见[验收现状](docs/DEVELOPMENT.md#验收现状)。

## 本机管理

没有看板在线时，电脑端每 5 秒更新 CPU 和内存，暂停网速和亮灭屏检测。首块屏幕连上后恢复每秒采样，CPU 和网速先显示「采集中」。已开启的 Magpie 共享每分钟查询一次。

在托盘菜单点「打开管理窗口」。有托盘时，关掉管理窗口仍会采集和发送数据。没有托盘的图形环境会直接显示窗口，关窗即退出。

| 页面 | 在这里可以做什么 |
| --- | --- |
| 设备 | 核对比对码、重命名或撤销指定屏幕。默认显示设备型号，名称只保存在这台电脑上。同时连接 USB 和 Wi-Fi 计作 **1 台在线设备、2 条通道** |
| 数据源 | 选择 Magpie 的共享范围，查看本轮采集时间与失败原因 |
| 设置 | 暂停或恢复 USB 转发。有托盘时可选择启动 Nook 后是否打开管理窗口 |

托盘保留在线摘要、配对确认、USB 开关和退出入口。USB 转发每次启动时默认启用。

使用命令行版时，保持 `nook-agent` 运行，用同一系统用户另开终端。桌面版运行时也可使用这些命令。配对时核对屏幕上的临时比对码，管理已配对设备时使用 `status` 列出的固定编号。

| 命令 | 行为 |
| --- | --- |
| `nook-agent status` | 查看采样、各台设备的编号与通道，以及等待确认的比对码 |
| `nook-agent approve <比对码>` | 核对一致后批准这台显示设备 |
| `nook-agent reject <比对码>` | 拒绝本次申请 |
| `nook-agent rename <编号> "<名称>"` | 设置本机显示名称，最长 32 个字符 |
| `nook-agent reset-name <编号>` | 恢复显示设备型号 |
| `nook-agent usb-off` / `nook-agent usb-on` | 暂停或恢复 Nook 建立的 USB 转发 |
| `nook-agent unpair <编号> --confirm` | 仅撤销指定设备的授权，断开它的所有通道，下次连接需重新配对 |
| `nook-agent magpie list` | 从本机读取可选订阅的服务商与匿名编号，不会开启共享 |
| `nook-agent magpie share <共享项...>` | 用空格分隔的 `total`、`providers`、订阅编号任意组合，替换全部共享项 |
| `nook-agent magpie off` | 关闭共享并停止定时采集 |

例如，`nook-agent magpie share total providers` 只共享今日总量和服务商分项。再执行 `nook-agent magpie share <订阅编号>`，共享范围就只剩这个订阅的额度。用 `status` 查看当前范围。

Nook 默认从 `~/.config/magpie/gateway.json` 读取端口。`XDG_CONFIG_HOME` 为绝对路径时，改用该目录下的 `magpie/gateway.json`。Windows 也接受以 `\` 或 `/` 开头的当前驱动器根路径。便携版可在启动前用 `NOOK_MAGPIE_CONFIG` 指定文件的完整绝对路径，优先级最高。

Nook 只向本机回环地址请求数据，不向屏幕发送账号名、邮箱、凭据或请求明细。

### 连接与隐私

手机或平板通过 mDNS 服务 `_nook._tcp.` 发现局域网内的电脑。每台设备单独授权，其 USB 和 Wi-Fi 共用同一份配对身份，通过 TCP 48231 上的 TLS WebSocket 传输数据。请仅允许可信局域网访问该端口。本机管理命令只对当前系统用户开放，不通过网络提供。

两端请一起升级到[协议 v4](docs/PROTOCOL.md)。电脑端只读取 `displays.json` 中的设备授权，Magpie 的共享选项保存在 `sharing.json`。已有多屏配对继续有效，未迁移的旧版单设备授权需重新配对。

macOS 将主机身份保存在 `~/Library/Application Support/Nook/`，Windows 和 Linux 使用当前用户的 `LocalApplicationData/Nook`。请勿将主机身份或配对文件打入安装包或复制到其他电脑。

## 从源码构建

### Android 显示端

准备 JDK 17 和 Android SDK 35。在仓库根目录运行以下命令。Windows 下将 `./gradlew` 换成 `.\gradlew.bat`。

```sh
cd android
./gradlew :app:assembleDebug :app:lintDebug :app:assembleRelease
```

将 `android/app/build/outputs/apk/debug/app-debug.apk` 安装到手机或平板即可试用。发布版 APK 默认未签名，安装前需自行签名。更新应用时请使用相同的签名证书。仓库不含签名材料。

### 主机

安装 .NET 11 SDK，在仓库根目录构建主机端。桌面版和命令行版共用 `Nook.Core` 的采样、传输、发现和配对逻辑。

```sh
cd host
dotnet build -c Release
```

发布 [Native AOT](https://learn.microsoft.com/dotnet/core/deploying/native-aot/cross-compile) 版本需要目标系统的工具链。请在对应系统的 `host/` 目录中，按需选择一条命令。

| 系统 | 桌面版 | 命令行版 |
| --- | --- | --- |
| macOS Apple Silicon | `./package-macos.sh` | `dotnet publish Nook.Agent -c Release -r osx-arm64` |
| Windows x64 | `dotnet publish Nook.Desktop -c Release -r win-x64` | `dotnet publish Nook.Agent -c Release -r win-x64` |
| Linux x64 | `dotnet publish Nook.Desktop -c Release -r linux-x64` | `dotnet publish Nook.Agent -c Release -r linux-x64` |

macOS 打包脚本按本机架构生成 `Nook.Desktop/bin/Release/Nook.app` 并做本地临时签名。该应用包[要求 macOS 14.0 或更高版本](host/Nook.Desktop/Info.plist)。其余发布产物位于各项目的 `bin/Release/net11.0/<RID>/publish/`。分发桌面版时请保留发布目录中的原生库。

## 参与开发

[产品与技术](docs/PRODUCT.md) · [界面规范](DESIGN.md) · [开发路线](docs/DEVELOPMENT.md) · [通信协议](docs/PROTOCOL.md) · [编码规范](docs/CODING.md) · [验收规范](docs/ACCEPTANCE.md)

提交问题时请注明系统版本、连接方式、复现步骤和实际表现。请先移除日志、图片中的账号、比对码、令牌、主机身份和真实用量。

## 许可

Nook 采用 [MIT 许可证](LICENSE)。第三方组件及素材来源见[第三方说明](THIRD_PARTY_NOTICES.md)。
