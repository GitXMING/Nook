# 任意主机的 AI 用量与订阅额度

**状态**　方向已确认，仅作规划，未实施、未验收。见[开发路线](../../../docs/DEVELOPMENT.md)。

```mermaid
flowchart TD
    A["现状 · Agent.StartAsync"] --> B{"PlatformMonitor.IsMini"}
    B -->|是| C["Agent.UpdateUsageAsync · Codex 额度与全部用量"]
    C --> D["Snapshot.Codex → readSnapshot(isMini) → CodexPanel"]
    B -->|否| E["HostPage 只显示机器指标"]
    F["目标 · 每台电脑独立决定是否启用数据源"] -->|启用| G["Nook.Core 读取本机摘要"]
    F -->|未启用| H["不采集用量，默认布局只显示机器指标"]
    G --> I["HostConnections 按主机保存额度、总量和分项"]
    I --> J["各屏展示所选电脑的数据"]
```

## v0.2 · 让数据源决定展示内容

Magpie 是统计数据源，服务商由上游的 `provider` 字段区分。当前 `Magpie.ReadAccounts` 只保留 `codex` 的额度，今日用量则包含所有服务商。目标是在 macOS、Windows、Linux 上都能从所选电脑的本机 Magpie 读取数据。每轮只读一次额度缓存和一次今日请求汇总，多屏共享结果。用户可以在平板并排看多个订阅的额度，在手机只看其中一个。切换电脑时，账号选择、用量和更新时间都跟随各自的主机记录。

v0.2 先通过现有本机管理入口启用 Magpie，明确允许下发的摘要。是否共享全机总量、服务商分项和各订阅额度分别决定。只授权某个订阅时，不能同时下发包含其他订阅的全机统计。显示端在授权范围内选择展示内容。

只去掉 [Agent](../../../host/Nook.Core/Agent.cs) 的机型判断，其他电脑发来的摘要仍会被 [readSnapshot](../../../android/app/src/main/java/com/yakun/nook/connection/Protocol.kt) 忽略。[PairingStore](../../../android/app/src/main/java/com/yakun/nook/connection/PairingStore.kt) 还会保存和读回 `mini`。实施时同时调整两端模型、[协议](../../../docs/PROTOCOL.md)、配对存储、看板和本机状态展示，移除用 `hello.kind` 判断数据源的逻辑。旧配对记录如何升级须在改动前确定。

### Magpie 的统计口径

以下依据上游 v0.1.6501。当前 [Magpie.cs](../../../host/Nook.Core/Magpie.cs) 只读取用户目录下的 `.config/magpie/gateway.json`。扩展到其他主机时，按[上游规则](https://github.com/yetone/magpie/blob/v0.1.6501/internal/appdir/appdir.go#L265-L275)核对便携目录、`XDG_CONFIG_HOME` 和默认目录。只访问本机回环地址。

| 看板内容 | 取数与边界 |
| --- | --- |
| 订阅额度 | 从[额度缓存](https://github.com/yetone/magpie/blob/v0.1.6501/docs/reference.md#L3301-L3335)按服务商、匿名账号分别展示实际返回的窗口、剩余比例、读取时间和可用的重置时间。不同窗口的百分比不相加。 |
| 今日总用量 | 沿用[现有计算口径](../../../docs/PRODUCT.md#codex-额度与今日总用量)，取[今日请求汇总](https://github.com/yetone/magpie/blob/v0.1.6501/docs/reference.md#L3559-L3578)的输入、输出、缓存读写和调用次数。覆盖全部渠道、服务商和 Agent，切换账号或筛选展示项不改变总量。 |
| 服务商分项 | 同一响应的 [`by`](https://github.com/yetone/magpie/blob/v0.1.6501/internal/usageapi/usageapi.go#L601-L610) 已有 [`provider` 分组](https://github.com/yetone/magpie/blob/v0.1.6501/internal/usage/ledger.go#L1177-L1182)，直接读取各组汇总。服务商用量不能归给某个订阅账号。 |

Magpie 的[账本可能含其他电脑同步来的请求](https://github.com/yetone/magpie/blob/v0.1.6501/internal/usage/request_page.go#L65-L70)。总量按所选电脑的 Magpie 账本标注。多个来源或多台电脑覆盖同一批请求时，直接求和会重复计数，先分开展示。

## v0.5 · 在电脑上管理数据源

桌面版与命令行共用 `Nook.Core` 的设置，管理启用状态、允许提供的订阅和采集状态。Android 只选择已获准展示的内容。凭据、邮箱、会话、路径和请求明细留在电脑上。

先在 `Nook.Core` 把 Magpie 的字段转换成通用摘要。看板组件只依赖来源、服务商、匿名账号、额度窗口和用量等展示数据。接入第二个实际来源时，按两者共用的读取需求提取适配接口。提前设计通用插件加载机制会增加部署和版本维护成本。第二个来源及其支持的统计维度待定。

## 验收依据

- 在 macOS、Windows、Linux 分别核对启用、未启用和启用后读取失败的展示。分别记录实机结果。额度或用量读取失败只影响对应区域，空列表、不可用与真实零值能区分，机器曲线继续更新。
- 对照上游核验多服务商、多账号和多窗口。两屏切换账号互不影响，切换主机后不残留上一台的读数。多屏和多组件共用[主机采集](host-efficiency.md)，读取次数不随屏数增加。
- 桌面与命令行读到同一份配置，未获准的订阅不下发。实施时同步修订[验收矩阵](../../../docs/ACCEPTANCE.md#验收矩阵)中按机型限定的 A4、C2、E2。
