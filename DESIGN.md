---
name: Nook
description: 横屏看板与桌面图标规范
colors:
  on-surface: "#F9F9FB"
  midnight-background: "#0C0C0E"
  midnight-surface: "#1B1B1F"
  midnight-controls: "#192426"
  midnight-on-surface-variant: "#CACACF"
  midnight-line: "#70F6A3"
  midnight-upload: "#B3BAFF"
  twilight-background: "#10204C"
  twilight-surface: "#1C305D"
  twilight-controls: "#132753"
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
| 订阅额度 | 单窗口 87 / 63，窄列 51，多窗口 26 | 订阅标题 35，紧凑时 23，低矮行内 16。重置时间 16 或 14 |
| 今日总用量 | 总数 40，紧凑时 29，长数字减 8 | 调用次数与标题同排，Token 与总数基线对齐，输入、输出和缓存 24 或 18 |

## Layout

- [NookApp](android/app/src/main/java/com/yakun/nook/ui/NookApp.kt) 在系统挖孔安全区内排版，背景仍铺满屏幕。常规顶栏高 58 dp，低于 480 dp 的窗口顶栏高 48 dp。空间紧张时依次收起分页点、品牌、电量和时钟，保留主机选择、连接状态和设置入口。
- [三套模板](docs/PRODUCT.md#模板与自定义布局)常规左右边距为 27 dp，窄屏收至 12 dp。综合看板的 AI 栏优先占可用宽度的 38%，窄屏最多一半。关闭共享时机器指标铺满整宽。系统监控和 AI 用量各自独占正文区。
- [QuotaPanel 和 Today](android/app/src/main/java/com/yakun/nook/ui/AiPanel.kt) 按系统字号折算可用空间。宽度达到 400 dp 时可并排显示两个订阅，窄栏保留一个。订阅区宽度达到 305 dp、扣除操作栏后高度达到 220 dp 时使用大标题。今日用量区达到 305 × 140 dp 时使用大号数字，235 × 108 dp 起保留三项细分。宽度足够而高度不足时改为单行总量，宽度至少 350 dp 时同排保留调用次数。主标题显示订阅名，点按切换，同一服务商多个账号在菜单内显示匿名编号。点右上「明细」可查看所有获准内容。每台电脑的选择保存在显示设备本机。
- 暗夜用满顶栏下方高度。`showGuides` 开启指标图标、分隔线和每图 5 条水平参考线。暮色关闭这些元素，内置模板在高度充足时为山景留出下方 30%，低矮横屏优先保留读数和曲线。`NookTheme` 在首次展示暮色或设置预览时后台解码[静态山景](android/app/src/main/res/drawable-nodpi/nook_twilight.png)，看板和预览复用同一张图，`Backdrop` 按各自尺寸用 `ContentScale.Crop` 铺满。

### 用量明细

[用量明细](android/app/src/main/java/com/yakun/nook/ui/AiDetails.kt) 复用顶栏和当前主机连接状态。点右上角关闭或按系统返回，回到同一看板。不使用窄弹窗。整页按需纵向滚动，表格超宽时可左右滑动。

- 扣除边距后按字号折算宽度达到 640 dp 时，每行可并排两个订阅。每项显示名称、匿名编号、额度读取时间，各窗口的剩余比例、进度条和可用的重置时间。
- 用量表逐行列出获准的总量和服务商分项。标签左对齐，Token、输入、输出、缓存和调用次数右对齐，使用精确整数。只在已获准且读到总量时高亮「全部」，不把分项相加推算总量。
- 明细页显示数据源和本轮查询时间。暮色背景压暗，避免山景影响下半屏阅读。

### 横屏适配

手机和平板只设计横屏布局。按窗口实际可用宽高排布，长宽比相同的屏幕也要分别检查可读性。1280 × 800 是现有平板的对照基准，避免把整页等比缩小到手机上。

- **高度有限**　先减少上下留白和辅助说明，保留主机、连接状态、读数和单位。暮色主题按可用高度调整山景留白，确保读数与背景有足够对比。
- **宽度有限**　优先保留读数和操作区，缩减栏间距，订阅明细可点开查看。机器指标窄且高时把曲线放在读数下面，宽高都不足时只显示读数。
- **操作区域**　首页无需纵向滚动。配对和设置允许滚动，8 位比对码单行完整显示。按字号折算后宽度不足 680 dp 时，设置页改为单栏。布局紧凑时仍保留至少 48 dp 的点击区域。

### 分栏设置

[设置页](android/app/src/main/java/com/yakun/nook/ui/Settings.kt)沿用顶栏的设置入口，进入后左上角只保留「返回」。两栏独立滚动，以细线分隔，使用不透明主题底色。暮色山景仅在主题预览内显示。

- **常规横屏**　[左栏](android/app/src/main/java/com/yakun/nook/ui/SettingsNavigation.kt)占宽度的 25%，固定左上角的「返回」。搜索框和分类共用滚动区域，键盘展开时仍可滚动查看结果。选中行用主题强调色、圆角底色和加粗文字。右栏仅展示当前分类，标题下附一句说明。操作行左侧放名称和说明，右侧放当前值、按钮或开关。
- **紧凑横屏**　按系统字号折算可用宽高，字号小于默认时按默认计算。宽度不足 900 dp 或高度不足 390 dp 时左栏收至 22%，隐藏搜索、组名和右栏说明，保留图标、分类名和组间细线。
- **单栏**　折算后宽度不足 680 dp 时，分类和详情依次占满窗口，二者左上角均保留「返回」。
- **充电管理**　[充电设置](android/app/src/main/java/com/yakun/nook/ui/ChargingSettings.kt)放在「连接与设备」组末尾。首行单列「Root 权限」，显示授权状态，按需提供「申请授权」或「打开管理器」。从管理器返回后自动确认。其下用细线分隔开关、开始电量、停止电量和状态。两个百分比使用 `Picker`，关闭管理时只读。打开通知正文时直接显示详情，单栏返回分类。状态行展示实际进度和故障原因，程序自动处理恢复和重试。
- **本机电量**　顶栏和充电设置共用[电量图标](android/app/src/main/java/com/yakun/nook/ui/Header.kt)。异常、恢复中、已暂停优先于系统读数，分别用告警、恢复箭头、暂停图标。充电中、已充满和仅接电源对应闪电、对勾和插头。设置和[电量组件](android/app/src/main/java/com/yakun/nook/ui/TileContent.kt)同时显示状态文字。

### 菜单和操作控件

[通用控件](android/app/src/main/java/com/yakun/nook/ui/NookControls.kt) 使用当前主题的 `surfaceContainer`、`primary` 和 `outlineVariant`。暗夜用深青灰底、薄荷绿强调，暮色用深蓝底、冰蓝强调。两套主题的弹出层使用不透明底色、1 dp 细边框和圆角，不叠加 Material 默认色调。按压反馈沿用主题主色。

- **菜单**　电脑、订阅、看板模板、添加组件和组件选项共用 `NookMenu`。16 dp 圆角，选中行向内留 8 dp，10 dp 圆角底色、主题色图标和对勾。每行不低于 48 dp。展开时箭头向上，内容超高时纵向滚动。添加组件为两列四行，操作项不带选中标记。
- **选择框**　看板上的订阅沿用标题字号。配置框内的选项带字段名和图标，展开时边框点亮，菜单与选择框等宽。自定义额度组件使用订阅名称，匿名编号只在需要区分账号时或选择固定账号及查看明细时出现。Token 组件与模板共用万、亿两位小数的格式。
- **弹窗与操作**　移除电脑、替换布局和组件配置共用 `NookDialog`，最大宽度 440 dp，20 dp 圆角，内容可以滚动，底部操作固定。主操作用强调色实底，次操作用浅色衬底，取消与关闭保持轻量。移除操作使用红色，组件移除与应用分开放置。
- **开关与状态**　屏幕联动和自动控制充电共用 `SettingToggle`，整行响应点击。联动开关显示实际授权状态，充电开关显示用户的选择。首次使用先授权，曾经授权的设备可直接打开开关，由应用核实当前权限。开启无需额外确认，失权时也能关闭。关闭管理后保留 Root 授权。配对搜索、候选行、取消操作及底部提示跟随主题，系统权限页由 Android 显示。

### 自定义网格

[BoardScreen](android/app/src/main/java/com/yakun/nook/ui/BoardEditor.kt) 统一显示和编辑。按系统字号折算空间，以 170 × 86 dp 为网格基准。模板按三等分使用整行。只有不带模板分栏的自由网格使用横向 8 dp、上下 2 dp 的外边距和组件内边距。

- **初始布局**　[BoardLayout.arrange](android/app/src/main/java/com/yakun/nook/BoardLayout.kt) 在综合看板左侧依次放 CPU、内存和网速。右侧有额度和总量时，前两份显示订阅额度，最后一份显示今日总用量、调用次数和细分。未共享总量时订阅区占满整栏。模板不预留空列，新增组件逐行查找首个空格。
- **保存**　未修改或恢复原样不写入。第一次修改模板时保存画布类型、网格行列和组件坐标，沿用原有边距、栏宽、山景留白和内容样式。移动、缩放或配置只更新指定组件，移除后留下空位。
- **编辑反馈**　编辑栏替代日常顶栏，网格点和组件边框只在编辑时显示。拖动主体移动，拖动右缘或下缘缩放，右下角 48 dp 范围可同时调整两边。预览吸附到网格，越界或重叠时标红并提示「位置冲突」，松手保留原位。无空格时提示缩小或移除组件，空白布局不能点「完成」。
- **窗口变化**　保存过的网格按原始坐标分屏，看板和编辑器共用「下一页」。跨页组件只在起点所在页显示，临时按可见格数收窄或缩短，其他页用淡色标出已占用区域。配置组件不会写入临时跨度，恢复窗口后仍用原尺寸。

## Components

- [Chart](android/app/src/main/java/com/yakun/nook/ui/Metrics.kt) 按真实时间绘制最近 60 秒。圆头折线宽 1.9 dp，末点半径 3.5 dp，同色填充从上到下由 38% 淡至 4%。上下行共用刻度，数值分行配方向箭头。缺值或采样间隔超过 2.5 秒时断开。
- [QuotaBar](android/app/src/main/java/com/yakun/nook/ui/AiPanel.kt) 画 `QuotaWindow.remaining`。暗夜启用 `segmentedBar`，常规高 20 dp，紧凑单窗口高 12 dp，50 格，每格占步长的 60%。暮色用 10 dp 圆头连续条。多窗口均缩至 8 dp，保留各自画法。底轨用 16% 不透明白色。
- `Today` 标题行右侧显示 `calls`，第二行单列 `Usage.totalTokens`（不足万用整数，满万或亿后保留两位小数），下行沿用 k、M 等单位分列输入、输出和缓存（`cached` 含读写）。[今日总用量](docs/PROTOCOL.md#ai-摘要) 取 Magpie 全部用量，切换订阅时保持不变。
- [ThemeOption](android/app/src/main/java/com/yakun/nook/ui/Settings.kt) 复用各自的背景、主线色和上传色。预览比例 16∶10，圆角 12 dp。选中时由 1 dp 轮廓线改为 2 dp 主色边框，并在名称旁打勾。
- macOS 菜单栏用 [App.MenuBarIcon](host/Nook.Desktop/App.cs) 绘制 38 × 34 px 单色显示器和三根柱，按 17 pt 高检查模板图标。[打包脚本](host/package-macos.sh) 用 `Assets/Application.png` 生成应用图标 `Nook.icns`。管理窗口及其他平台的托盘用 `Assets/Nook.png`，Windows 可执行文件用 `Assets/Nook.ico`。

## 桌面管理窗口

[ManagementWindow](host/Nook.Desktop/ManagementWindow.cs) 沿用 Avalonia Fluent。顶部保留主机名、在线设备与通道数量、机器读数。下方三个标签页各自滚动，切换页面时顶部概览保持可见。

- **设备**　待确认请求排在已配对屏幕之前。名称下显示固定编号和通道，右侧保留逐台操作。撤销前展示目标名称与编号。
- **数据源**　集中展示 Magpie 共享范围、采集时间和当前失败原因。编辑时再展开订阅列表。
- **设置**　展示局域网发现及 USB 转发状态。有托盘时显示启动偏好。退出入口与窗口关闭动作分开。
