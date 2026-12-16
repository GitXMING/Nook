---
name: Nook
description: 横屏看板与桌面图标规范
colors:
  on-surface: "#F9F9FB"
  midnight-background: "#0C0C0E"
  midnight-surface: "#1B1B1F"
  midnight-on-surface-variant: "#CACACF"
  midnight-line: "#70F6A3"
  midnight-upload: "#B3BAFF"
  twilight-background: "#10204C"
  twilight-surface: "#1C305D"
  twilight-on-surface-variant: "#E0EAFF"
  twilight-line: "#AAE7FF"
  twilight-download: "#B7BFFF"
  twilight-upload: "#FFC996"
  twilight-quota-text: "#FFE3C1"
  connected: "#64F8A2"
  asleep: "#FFCF97"
---

# Nook 界面规范

## Overview

在桌边一眼读出当前值和剩余额度，靠近后能看清趋势、单位和更新时间。首页用留白或细线分区，数字和曲线直接画在背景上。按 [B1、B2](docs/ACCEPTANCE.md#验收矩阵) 在 1280 × 800 横屏核对两种主题。

下文尺寸对应当前横屏平板。手机和平板的[横屏适配与自由编排](.agents/notes/proposed/android-widgets.md)以及[电脑端管理窗口](.agents/notes/proposed/desktop-management.md)仍在规划中。

## Colors

[NookTheme.kt](android/app/src/main/java/com/yakun/nook/ui/NookTheme.kt) 的 `themes` 定义两套 `NookStyle`。通用控件取 `MaterialTheme.colorScheme`，图表取 `LocalStyle.current`。`line` 同时用于 CPU、内存和主色。

- 暗夜 `midnight`（默认）的下载线和额度条与主线共用薄荷绿。上传用淡紫，网速与额度数字用 `onSurface`。
- 暮色 `twilight`（手动）的主线用冰蓝，下载用淡紫，上传和额度条共用杏色。网速数字跟随方向色，单窗口剩余数字用 `quotaText`。
- [Connection](android/app/src/main/java/com/yakun/nook/ui/Header.kt) 用 9 dp 圆点配文字。已连接用绿，已休眠用橙，离线取 `colorScheme.error`。图表颜色不随连接状态变化。

## Typography

`Label` 用系统字体和 `numberStyle` 的等宽数字（`tnum`），关闭额外字体留白。下表单位为 sp，双值按暗夜、暮色排列。

| 位置 | 粗体读数 | 辅助信息 |
| --- | --- | --- |
| 机器指标 | CPU 51，已用内存 40（紧凑时 31），网速 30 / 26（超过 4 字符减 4） | 标题 22 粗体，时间范围 14 |
| 订阅额度 | 单窗口 87 / 63，窄列 51，多窗口 26 | 数据源标题 32，紧凑时 20，重置时间单窗口 16、多窗口 14 |
| 今日总用量 | 总数 36，超过 8 字符用 28 | Token 和调用次数 15，与总数基线对齐 |

## Layout

- [HostPage](android/app/src/main/java/com/yakun/nook/ui/NookApp.kt) 位于 58 dp 顶栏下方，左右各留 27 dp。主机共享 AI 摘要时两栏权重为 0.62 和 0.38，中线两侧各留 23 dp。关闭共享时三行指标等高铺满整宽。首页不纵向滚动，点击目标至少 48 dp。
- [AiPanel](android/app/src/main/java/com/yakun/nook/ui/AiPanel.kt) 按系统字号折算可用空间。宽度达到 400 dp 时可并排显示两个订阅，窄栏保留一个。宽高达到 305 × 410 dp 时展开总量明细。空间不足时以紧凑数字呈现，点标题行可查看所有获准内容。每台电脑的选择保存在显示设备本机。
- 暗夜用满顶栏下方高度，读数列宽 185 dp。`showGuides` 开启指标图标、分隔线和每图 5 条水平参考线。暮色关闭这些元素，读数列宽 155 dp，内容只占可用高度的上方 70%。`Backdrop` 用 `ContentScale.Crop` 铺满 [静态山景](android/app/src/main/res/drawable-nodpi/nook_twilight.png)，让下方山脊和弯月露出。

### 横屏适配规划

手机和平板只设计横屏布局。按窗口实际可用宽高排布，长宽比相同的屏幕也要分别检查可读性。1280 × 800 是现有平板的对照基准，避免把整页等比缩小到手机上。

- **高度有限**　先减少上下留白和辅助说明，保留主机、连接状态、读数和单位。暮色主题按可用高度调整山景留白，确保读数与背景有足够对比。
- **宽度有限**　优先保留读数和操作区，缩减栏间距，订阅明细可点开查看。宽度充足时给曲线和并排组件更多空间，曲线仍展示最近 60 秒。
- **操作区域**　首页无需纵向滚动。配对和设置允许滚动，8 位比对码应完整可见。布局紧凑时仍保留至少 48 dp 的点击区域。

## Components

- [Chart](android/app/src/main/java/com/yakun/nook/ui/Metrics.kt) 按真实时间绘制最近 60 秒。圆头折线宽 1.9 dp，末点半径 3.5 dp，同色填充从上到下由 38% 淡至 4%。上下行共用刻度，数值分行配方向箭头。缺值或采样间隔超过 2.5 秒时断开。
- [QuotaBar](android/app/src/main/java/com/yakun/nook/ui/AiPanel.kt) 画 `QuotaWindow.remaining`。暗夜启用 `segmentedBar`，高 20 dp，50 格，每格占步长的 60%。暮色用 10 dp 圆头连续条。多窗口均缩至 8 dp，保留各自画法。底轨用 16% 不透明白色。
- `Today` 上行显示 `Usage.totalTokens` 和 `calls`，下行分列输入、输出和缓存（`cached` 含读写）。[今日总用量](docs/PROTOCOL.md#ai-摘要) 取 Magpie 全部用量，切换订阅或服务商分项时保持不变。
- [ThemeOption](android/app/src/main/java/com/yakun/nook/ui/Settings.kt) 复用各自的背景、主线色和上传色。预览比例 16∶10，圆角 12 dp。选中时由 1 dp 轮廓线改为 2 dp 主色边框，并在名称旁打勾。
- macOS 菜单栏用 [App.MenuBarIcon](host/Nook.Desktop/App.cs) 绘制 38 × 34 px 单色显示器和三根柱，按 17 pt 高检查模板图标。[打包脚本](host/package-macos.sh) 用 `Assets/Application.png` 生成应用图标 `Nook.icns`。管理窗口及其他平台的托盘用 `Assets/Nook.png`，Windows 可执行文件用 `Assets/Nook.ico`。
