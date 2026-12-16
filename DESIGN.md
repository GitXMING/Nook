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

在桌边一眼读出当前值和剩余额度，靠近后能看清趋势、单位和更新时间。首页用留白或细线分区，数字和曲线直接画在背景上。按 [B1–B5](docs/ACCEPTANCE.md#验收矩阵) 核对两种主题、三套模板与自定义布局。

下文分别说明常规横屏和紧凑布局。模板与自由编排的取舍见[横屏适配与自由编排](.agents/notes/proposed/android-widgets.md)，桌面端见[电脑端管理窗口](.agents/notes/proposed/desktop-management.md)。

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
| 紧凑机器指标 | CPU 36，已用内存 25（三位数容量用 19），网速 20，极低行高用 17 | 标题 16，低矮行在曲线上方显示 15，单位 14 |
| 订阅额度 | 单窗口 87 / 63，窄列 51，多窗口 26 | 数据源标题 32，紧凑时 20，重置时间单窗口 16、多窗口 14 |
| 今日总用量 | 总数 36，超过 8 字符用 28 | Token 和调用次数 15，与总数基线对齐 |

## Layout

- [NookApp](android/app/src/main/java/com/yakun/nook/ui/NookApp.kt) 在系统挖孔安全区内排版，背景仍铺满屏幕。常规顶栏高 58 dp，低于 480 dp 的窗口顶栏高 48 dp。空间紧张时依次收起分页点、品牌、电量和时钟，保留主机选择、连接状态和设置入口。
- [三套模板](docs/PRODUCT.md#模板与自定义布局)常规左右边距为 27 dp，窄屏收至 12 dp。综合看板的 AI 栏优先占可用宽度的 38%，窄屏最多一半。关闭共享时机器指标铺满整宽。系统监控和 AI 用量各自独占正文区。
- [AiPanel](android/app/src/main/java/com/yakun/nook/ui/AiPanel.kt) 按系统字号折算可用空间。宽度达到 400 dp 时可并排显示两个订阅，窄栏保留一个。宽高达到 305 × 410 dp 时展开总量明细。空间不足时以紧凑数字呈现，点标题行可查看所有获准内容。每台电脑的选择保存在显示设备本机。
- 暗夜用满顶栏下方高度。`showGuides` 开启指标图标、分隔线和每图 5 条水平参考线。暮色关闭这些元素，内置模板在高度充足时为山景留出下方 30%，低矮横屏优先保留读数和曲线。`Backdrop` 用 `ContentScale.Crop` 铺满[静态山景](android/app/src/main/res/drawable-nodpi/nook_twilight.png)。

### 横屏适配

手机和平板只设计横屏布局。按窗口实际可用宽高排布，长宽比相同的屏幕也要分别检查可读性。1280 × 800 是现有平板的对照基准，避免把整页等比缩小到手机上。

- **高度有限**　先减少上下留白和辅助说明，保留主机、连接状态、读数和单位。暮色主题按可用高度调整山景留白，确保读数与背景有足够对比。
- **宽度有限**　优先保留读数和操作区，缩减栏间距，订阅明细可点开查看。机器指标窄且高时把曲线放在读数下面，宽高都不足时只显示读数。
- **操作区域**　首页无需纵向滚动。配对和设置允许滚动，8 位比对码单行完整显示。按字号折算后宽度不足 680 dp 时，设置页改为单栏。布局紧凑时仍保留至少 48 dp 的点击区域。

### 自定义网格

[BoardEditor](android/app/src/main/java/com/yakun/nook/ui/BoardEditor.kt) 与日常看板共用网格。两套主题的自定义布局都使用顶栏下方的可用高度。横向各留 8 dp、上下各留 2 dp，按放大后的系统字号折算空间，以 170 × 86 dp 为一格计算整列、整行，至少一列一行。

- **初始布局**　以 4 列 3 行为例，综合看板有 AI 摘要时，机器指标占左两列，额度、Token 和调用次数占第三列，第四列留空。只显示一组指标时占前三列。新增组件从上到下逐行查找首个空格。
- **编辑反馈**　编辑栏替代日常顶栏，网格点和组件边框只在编辑时显示。拖动主体移动，拖动右缘或下缘缩放，右下角 48 dp 范围可同时调整两边。预览吸附到网格，越界或重叠时标红并提示「位置冲突」，松手保留原位。无空格时提示缩小或移除组件，空白布局不能点「完成」。
- **窗口变化**　[BoardLayout.arrange](android/app/src/main/java/com/yakun/nook/BoardLayout.kt) 优先保留位置与跨度，必要时缩成单格。总格数不足时，日常看板用「下一页」查看其余组件，编辑器增行并允许滚动。临时排布不覆盖本机记录。

## Components

- [Chart](android/app/src/main/java/com/yakun/nook/ui/Metrics.kt) 按真实时间绘制最近 60 秒。圆头折线宽 1.9 dp，末点半径 3.5 dp，同色填充从上到下由 38% 淡至 4%。上下行共用刻度，数值分行配方向箭头。缺值或采样间隔超过 2.5 秒时断开。
- [QuotaBar](android/app/src/main/java/com/yakun/nook/ui/AiPanel.kt) 画 `QuotaWindow.remaining`。暗夜启用 `segmentedBar`，高 20 dp，50 格，每格占步长的 60%。暮色用 10 dp 圆头连续条。多窗口均缩至 8 dp，保留各自画法。底轨用 16% 不透明白色。
- `Today` 上行显示 `Usage.totalTokens` 和 `calls`，下行分列输入、输出和缓存（`cached` 含读写）。[今日总用量](docs/PROTOCOL.md#ai-摘要) 取 Magpie 全部用量，切换订阅或服务商分项时保持不变。
- [ThemeOption](android/app/src/main/java/com/yakun/nook/ui/Settings.kt) 复用各自的背景、主线色和上传色。预览比例 16∶10，圆角 12 dp。选中时由 1 dp 轮廓线改为 2 dp 主色边框，并在名称旁打勾。
- macOS 菜单栏用 [App.MenuBarIcon](host/Nook.Desktop/App.cs) 绘制 38 × 34 px 单色显示器和三根柱，按 17 pt 高检查模板图标。[打包脚本](host/package-macos.sh) 用 `Assets/Application.png` 生成应用图标 `Nook.icns`。管理窗口及其他平台的托盘用 `Assets/Nook.png`，Windows 可执行文件用 `Assets/Nook.ico`。

## 桌面管理窗口

[ManagementWindow](host/Nook.Desktop/ManagementWindow.cs) 沿用 Avalonia Fluent。顶部保留主机名、在线设备与通道数量、机器读数。下方三个标签页各自滚动，切换页面时顶部概览保持可见。

- **设备**　待确认请求排在已配对屏幕之前。名称下显示固定编号和通道，右侧保留逐台操作。撤销前展示目标名称与编号。
- **数据源**　集中展示 Magpie 共享范围、采集时间和当前失败原因。编辑时再展开订阅列表。
- **设置**　展示局域网发现及 USB 转发状态。有托盘时显示启动偏好。退出入口与窗口关闭动作分开。
