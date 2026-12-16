# Nook

Nook 把 Android 平板变成电脑状态看板。把平板放在桌边，就能看到 CPU、内存和上下行网速最近 60 秒的变化。左右滑动切换电脑，插线优先走 USB，拔线后通过同一局域网接续。

| 暗夜 · 默认 | 暮色 |
| --- | --- |
| [![暗夜主题参考](docs/images/nook-midnight.png)](docs/images/nook-midnight.png) | [![暮色主题参考](docs/images/nook-twilight.png)](docs/images/nook-twilight.png) |

上图为主题参考，读数仅作示例。首次启动使用暗夜，可在设置中切换到暮色。Mac mini 还可以通过本机 Magpie 显示 Codex 订阅额度和「今日总用量」。总用量包括全部渠道、供应商及缓存读写，其他电脑使用整页展示机器指标。

## 运行条件

- **平板**需要 Android 8.1（API 27）或更高版本，采用横屏布局。查看指标、配对和切换电脑均无需 Root。
- **电脑**运行 Nook 桌面版或命令行版，任选其一。桌面版提供托盘菜单，命令行版可在没有图形桌面的环境中运行。
- **连接**可使用同一局域网或 USB。局域网模式不需要 ADB。使用 USB 时，电脑需安装 [Android SDK Platform Tools](https://developer.android.com/tools/releases/platform-tools)，平板需开启 USB 调试，只授权可信电脑。
- **验证范围**涵盖 Android 平板与 Apple Silicon Mac mini 的连接。Windows x64、Linux x64 已通过目标编译，原生发布和实机联调待验证。多台电脑间的切换与屏幕联动也需要更多实机验证。

## 连接第一台电脑

1. 按[构建说明](#从源码构建)安装平板应用，在电脑上启动 `Nook` 或 `nook-agent`。
2. 让两端接入同一局域网，或用 USB 数据线连接。使用局域网时，允许主机端访问本地网络。
3. 在平板的「添加电脑」中选择主机。核对两端的 8 位比对码，在托盘菜单或[本机命令行](#本机管理)确认。每台主机同时授权一台平板，确认新平板会替换先前的授权。
4. 配对后，平板自动显示当前主机的数据。可从设置继续添加电脑，通过顶栏主机名或横滑切换。切换连接方式时保留选中的电脑。

屏幕联动默认关闭。启用后 Nook 会请求平板的系统锁屏权限，仅跟随当前主机新发出的显示器亮灭事件。关闭联动会撤销这项权限。

### 本机管理

在无桌面机器上启动 `nook-agent`，从同一系统用户的另一个终端运行以下命令。桌面版运行时也能使用这些管理命令。本机命令不通过网络暴露。

| 命令 | 行为 |
| --- | --- |
| `nook-agent status` | 查看连接、采样与等待确认的比对码 |
| `nook-agent approve <比对码>` | 核对一致后批准当前平板 |
| `nook-agent reject <比对码>` | 拒绝本次申请 |
| `nook-agent usb-off` / `nook-agent usb-on` | 暂停或恢复 Nook 建立的 USB 转发 |
| `nook-agent unpair --confirm` | 撤销当前平板的授权。重新使用时需重新配对 |

USB 与 Wi-Fi 使用同一份身份。发现依赖 mDNS 服务 `_nook._tcp.`，数据通道为 TCP 48231 上的 TLS WebSocket。仅允许可信局域网访问。macOS 把主机身份保存在 `~/Library/Application Support/Nook/`，Windows 和 Linux 使用当前用户的 `LocalApplicationData/Nook`。不要把身份或配对文件打进安装包或复制给其他主机。

## 从源码构建

### 平板

使用 JDK 17 和 Android SDK 35，最低运行版本 Android 8.1（API 27）。仓库包含 Gradle Wrapper。

```sh
cd android
./gradlew :app:assembleDebug :app:lintDebug :app:assembleRelease
```

开发包位于 `app/build/outputs/apk/debug/app-debug.apk`。发布构建默认输出未签名 APK。安装前签名，更新已安装应用时保持证书一致。仓库不含签名材料。

### 主机

在 `host/` 目录使用 .NET 11 SDK。`dotnet build -c Release` 构建解决方案。`Nook.Core` 负责采样、传输、发现和配对。`Nook.Desktop` 和 `Nook.Agent` 分别是桌面和无桌面入口。

[Native AOT 需要目标系统工具链](https://learn.microsoft.com/dotnet/core/deploying/native-aot/cross-compile)。以下命令分别在对应系统上执行。桌面版需保留发布目录中的原生库。

| 系统 | 桌面版 | 无桌面版 |
| --- | --- | --- |
| macOS Apple Silicon | `./package-macos.sh` | `dotnet publish Nook.Agent -c Release -r osx-arm64` |
| Windows x64 | `dotnet publish Nook.Desktop -c Release -r win-x64` | `dotnet publish Nook.Agent -c Release -r win-x64` |
| Linux x64 | `dotnet publish Nook.Desktop -c Release -r linux-x64` | `dotnet publish Nook.Agent -c Release -r linux-x64` |

- macOS 打包脚本按本机架构生成 `Nook.Desktop/bin/Release/Nook.app` 并做本地临时签名。其余发布产物在各项目的 `bin/Release/net11.0/<RID>/publish/`。
- Linux 无图形会话优先使用 `nook-agent`。有图形会话但缺少系统托盘时，桌面版可显示管理窗口。显示器状态依赖平台提供的接口，没有可靠状态时不触发平板亮灭。
- 只在 Mac mini 上从 `~/.config/magpie/gateway.json` 读取本机端口。未安装或不可用时，对应区域显示不可用，机器指标继续更新。

## 参与开发

[产品与技术](docs/PRODUCT.md) · [界面规范](DESIGN.md) · [开发路线](docs/DEVELOPMENT.md) · [通信协议](docs/PROTOCOL.md) · [编码规范](docs/CODING.md) · [验收规范](docs/ACCEPTANCE.md)

提交问题时请注明系统版本、连接方式、复现步骤和实际表现。请先移除日志、图片中的账号、比对码、令牌、主机身份和真实用量。

## 许可

Nook 采用 [MIT 许可证](LICENSE)。第三方组件及素材来源见[第三方说明](THIRD_PARTY_NOTICES.md)。
