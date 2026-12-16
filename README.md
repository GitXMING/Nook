<h1 align="center">
  <img src="host/Nook.Desktop/Assets/Application.png" alt="" width="42" align="absmiddle" style="width: 1.3em; vertical-align: middle;" />
  <span style="vertical-align: middle;">Nook · 一隅</span>
</h1>

<p align="center">
  <strong>把 Android 平板变成电脑的实时状态看板</strong>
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

编译时，风扇响了几秒又安静下来。刚才 CPU 占用有多高？不用切出编辑器，往桌边看一眼，那段曲线还在。Nook 每秒更新一次，用曲线记录**最近 60 秒**的 CPU 占用、内存用量和上下行网速。

## 快速开始

第一次使用，建议让平板和电脑接入**同一局域网**，并允许电脑上的 Nook 访问本地网络。这样无需数据线、ADB 或云端账号。也可以直接用 [USB 数据线连接](#运行条件)。

1. **启动 Nook**　按[构建说明](#从源码构建)在平板上安装并打开应用，在电脑上启动桌面版 `Nook` 或命令行版 `nook-agent`。
2. **选择电脑**　平板首次启动 Nook 时会进入「添加电脑」。在列表中找到你的电脑，点「配对」。
3. **在电脑上确认**　核对两端显示的 8 位比对码。确认一致后，在托盘菜单或管理窗口点「确认配对」。命令行用户可在[本机终端](#本机管理)完成确认。

配对成功后，平板会自动显示这台电脑的状态。一台平板可以添加多台电脑，但**每台电脑同时只授权一台平板**。确认新平板会替换原有授权。

## 看板一览

- **切换电脑**　在「设置 → 添加电脑」里配对另一台电脑。左右滑动看板，或点顶栏的电脑名切换。每台电脑都有自己的曲线，断线后仍能看到上次读数和更新时间。
- **拔线后继续看**　连接同一台电脑时，Nook 优先使用 USB。拔线后，只要局域网连接可用，Wi-Fi 就会自动接续。当前选中的电脑保持不变，也无需重新配对。
- **挑选主题**　默认的「暗夜」用薄荷绿勾勒曲线，「暮色」把山脊和弯月留在屏幕下方。在「设置 → 外观 → 主题」中切换，已有曲线会保留。
- **屏幕联动**　设置中的「跟随选中的电脑亮灭屏」默认关闭。开启后，平板只跟随当前电脑上报的显示器亮灭变化，断线不会关屏。开启时需授予系统锁屏权限，关闭时会撤销权限。

### Mac mini 上的 Codex 与 Magpie

在 Mac mini 上运行 Magpie 后，看板右侧会显示 **Codex 订阅剩余额度**。如果 Magpie 提供了重置时间，也会一并显示。点账号名可以切换账号。

下方的[「今日总用量」](docs/PRODUCT.md#codex-额度与今日总用量)汇总这台 Mac mini 上 Magpie 的全部渠道、供应商和 Agent，包含缓存读写。**切换账号只改变上方的额度，下方的总用量不变。**

Nook 从本机 `~/.config/magpie/gateway.json` 读取端口。未安装 Magpie 或读取失败时，对应区域会提示不可用，电脑指标照常更新。其他电脑用整页展示 CPU、内存和网速。

## 运行条件

| 设备或连接方式 | 要求 |
| --- | --- |
| 平板 | Android 8.1（API 27）或更高版本，横屏使用，无需 Root |
| 电脑 | macOS、Windows 或 Linux。桌面版提供托盘菜单，Linux 桌面缺少托盘时可用管理窗口。无图形界面时使用 `nook-agent` |
| 局域网 | 两端接入同一可信局域网，允许 Nook 访问本地网络 |
| USB | 电脑安装 [Android SDK Platform Tools](https://developer.android.com/tools/releases/platform-tools)，用数据线连接平板。平板开启 USB 调试，只授权可信电脑 |

**验证进度**　Android 平板与 Apple Silicon Mac mini 已完成实机连接验证。Windows x64 和 Linux x64 已通过目标编译，原生发布和实机联调待验证。多台电脑间的切换与屏幕联动仍需更多实机验证。

## 本机管理

使用命令行版时，保持 `nook-agent` 运行，用同一系统用户另开终端。先运行 `nook-agent status` 查看比对码，与平板核对一致后，再运行 `nook-agent approve <比对码>`。桌面版运行时也可使用这些命令。

| 命令 | 行为 |
| --- | --- |
| `nook-agent status` | 查看连接、采样与等待确认的比对码 |
| `nook-agent approve <比对码>` | 核对一致后批准当前平板 |
| `nook-agent reject <比对码>` | 拒绝本次申请 |
| `nook-agent usb-off` / `nook-agent usb-on` | 暂停或恢复 Nook 建立的 USB 转发 |
| `nook-agent unpair --confirm` | 撤销当前平板的授权，下次连接需重新配对 |

### 连接与隐私

平板通过 mDNS 服务 `_nook._tcp.` 发现局域网内的电脑。USB 和 Wi-Fi 共用同一份配对身份，通过 TCP 48231 上的 TLS WebSocket 传输数据。请仅允许可信局域网访问该端口。本机管理命令只对当前系统用户开放，不通过网络提供。

macOS 将主机身份保存在 `~/Library/Application Support/Nook/`，Windows 和 Linux 使用当前用户的 `LocalApplicationData/Nook`。请勿将主机身份或配对文件打入安装包或复制到其他电脑。

## 从源码构建

### 平板

准备 JDK 17 和 Android SDK 35。在仓库根目录运行以下命令。Windows 下将 `./gradlew` 换成 `.\gradlew.bat`。

```sh
cd android
./gradlew :app:assembleDebug :app:lintDebug :app:assembleRelease
```

将 `android/app/build/outputs/apk/debug/app-debug.apk` 安装到平板即可试用。发布版 APK 默认未签名，安装前需自行签名。更新应用时请使用相同的签名证书。仓库不含签名材料。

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
