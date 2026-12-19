# Nook 通信协议 v4

主机与 Android 显示端只使用 v4。每台显示设备单独配对，同一设备与同一主机之间的 USB、Wi-Fi 通道共用一份授权。所有主机使用同一套[快照字段](#快照口径)，按本机共享设置提供 [AI 摘要](#ai-摘要)。

```mermaid
sequenceDiagram
    participant T as Android 显示端
    participant M as 主机
    T->>M: 连接 WSS 并取得证书
    M->>T: hello
    T->>T: 核对证书摘要与 hostId
    alt 首次添加且用户点选
        T->>M: pair（token、model）
        Note over T,M: 两端显示比对码，在主机确认
        alt 批准
            M->>T: paired
        else 拒绝或超时
            M->>T: error，关闭该连接
        end
    else 已保存相同证书身份
        T->>M: auth（token、model）
        opt 授权不存在
            M->>T: revoked，关闭该连接
            T->>T: 移除这台电脑的配对
        end
    end
    opt 配对或认证成功
        M->>T: 下一次成功采样后发送 snapshot
        M-->>T: 每秒 metrics，主机名变更时用 snapshot 替代
        M-->>T: 共享范围变化发 sharing，查询完成发 ai
        M-->>T: 独立的 screen 事件
        opt 主机撤销这台设备
            M->>T: revoked，断开该设备的全部通道
            T->>T: 移除这台电脑的配对
        end
    end
```

## 通道和身份

- 两种路径使用同一个 `wss://nook.local:48231/` 服务。USB 通过 [ADB 设备跟踪与逐台转发](PRODUCT.md#usb-发现与转发)连接 Android 回环地址，Wi-Fi 通过 Bonjour `_nook._tcp.` 发现局域网地址。每条通道都要单独认证。
- 使用 UTF-8 JSON 文本消息，每条含整数 `v = 4` 和字符串 `type`。两端拒绝其他版本。Android 先验证证书、主机名和 `hostId`，只向证书身份一致的主机发送已保存的令牌。证书变更视为新主机。
- `hostId` 是 TLS 叶证书 DER 的 SHA-256 小写十六进制。Android 每次申请配对生成随机 32 字节 `token`，编码为 64 位小写十六进制。两端显示 `SHA256(UTF8(hostId + token))` 的小写十六进制前 8 位。用户在托盘、管理窗口或本机命令行核对后授权。比对码只用于本次确认。
- [Protocol.ReadRequestAsync](../host/Nook.Core/Network/Protocol.cs) 接收最多 1024 字节的请求，可跨帧。每条连接只接受一条 `pair` 或 `auth`。[NookServer.ReceiveAsync](../host/Nook.Core/Network/NookServer.cs) 拒绝后续客户端业务消息并关闭该连接。未认证通道不接收遥测数据。

## 消息

| 方向 | type | 其余字段和语义 |
| --- | --- | --- |
| 主机 → 显示端 | `hello` | 主机证书摘要 `hostId` 和主机显示名 `name` |
| 显示端 → 主机 | `pair` / `auth` | 必填 `token` 和 `model`。前者为新申请或本机已保存的凭据，后者为去掉首尾空白的 Android `Build.MODEL`，长度 1–128 个 UTF-16 代码单元，禁止控制字符、U+2028 和 U+2029 |
| 主机 → 显示端 | `paired` | 本次配对已确认。已有凭据的普通重连不发送此消息 |
| 主机 → 显示端 | `snapshot` | 完整状态，含 `seq`、主机名 `name`、机器读数 `sample` 和可空的 `ai`。认证后第一份状态和主机名变更时发送 |
| 主机 → 显示端 | `metrics` | `seq` 和[机器读数](#快照口径)的全部字段，直接放在消息顶层。每秒采样，数值相同仍发送 |
| 主机 → 显示端 | `sharing` | `seq` 与新的 `ai`，立即整体替换原摘要。关闭共享发 `null`，启用或调整范围先发采集中 |
| 主机 → 显示端 | `ai` | `seq`、`checkedAt`、`ledger`、`quotas`，字段均必填。按下文的[摘要更新](#摘要更新)规则合并 |
| 主机 → 显示端 | `screen` | `awake` 为布尔值。仅传新事件，不缓存重放。仅选中主机的当前通道有联动权。忽略首份快照前的事件，通道切换后丢弃旧通道[排队中的事件](PRODUCT.md#多主机双通道与亮灭屏) |
| 主机 → 显示端 | `revoked` | 无额外字段。主机已撤销该授权，或 `auth` 提交的令牌摘要未匹配到授权。显示端移除对应主机并提示可重新添加 |
| 主机 → 显示端 | `error` | `message` 为用户可读的简短原因，失败连接关闭。保留现有配对 |

## 设备授权与撤销

1. **申请**　主机按比对码区分待确认请求。已授权的令牌和重复的待确认比对码会被拒绝。申请等待确认的时限为 2 分钟。批准一台设备只新增一份授权，其余设备的通道继续工作。
2. **管理**　[ServerIdentity](../host/Nook.Core/Network/ServerIdentity.cs) 为每份授权分配本机唯一的 8 位小写十六进制编号，按 `SHA256(UTF8(token))` 核验凭据。设备编号只用于本机管理。显示名默认取 `model`，认证成功后更新型号，保留自定义别名。编号、别名、型号、IP 和 USB 传输编号都不能用于认证。
3. **在线**　[NookServer.Connections](../host/Nook.Core/Network/NookServer.cs) 按授权编号统计已认证通道。一个编号有任一活动通道即计 1 台在线设备。待确认请求不计入已配对或在线数量。两台设备中，一台使用双通道、另一台只用 Wi-Fi，合计 2 台在线、3 条通道。各设备共享同一份采样和授权范围，不能通过 WSS 管理主机或订阅单独字段。
4. **撤销**　电脑按设备编号删除授权，停止向其分发数据并向该设备的各活动通道发送 `revoked` 后关闭连接。离线设备以旧凭据重连时也会收到 `revoked`。[HostConnections](../android/app/src/main/java/com/yakun/nook/connection/HostConnections.kt) 只删除对应主机的配对，断开与它的所有通道并忽略旧连接迟到的消息。普通断线保留授权。Android 主动移除一台电脑只清理本机记录，电脑上的授权由电脑用户单独撤销。

### 本机存储与升级

- Android 的 [PairingStore](../android/app/src/main/java/com/yakun/nook/connection/PairingStore.kt) 只加密保存主机 `id`、`name` 和 `token`，不读写电脑型号。密钥由 Android Keystore 保护。
- 电脑在 `identity.pfx` 中保存证书身份，授权列表只读写 `displays.json`。每条授权含设备编号 `id`、令牌摘要 `hash`、Android 显示设备型号 `model` 和可空的别名 `alias`。

两端一起升级。保留主机证书、授权列表和 Android 加密记录即可沿用配对。显示内容由当前主机的快照决定。禁止将令牌、配对码或私钥写入日志。

## 快照口径

```mermaid
flowchart TD
    A["HostConnections.receive · 每条 Link 独立处理"] --> B{"有完整基线吗？"}
    B -->|无| C{"首份状态为 snapshot？"}
    C -->|否| X["关闭该通道，重连取完整状态"]
    C -->|是| F["保存完整状态和机器收帧时间"]
    B -->|有| D{"seq 连续且机器读数未过期？"}
    D -->|否| X
    D -->|是| E{"消息类型"}
    E -->|"snapshot 或 metrics，at 递增"| F
    E -->|"sharing 或 ai"| G["只替换或更新摘要，不延长机器有效期"]
    F --> H{"Link.canTakeOver · 进度不落后？"}
    G --> H
    H -->|否| I["仅更新该通道，等待追平"]
    H -->|是| J["当前通道优先 USB，同一 at 只画一次"]
```

`snapshot.sample` 与 `metrics` 共用以下字段。完整状态中 `snapshot.ai` 必填，关闭共享时为 `null`，开启时为 [AI 摘要](#ai-摘要)。

| 字段 | 类型与单位 |
| --- | --- |
| `at` | Unix 毫秒整数。同一次采样在 USB 和 Wi-Fi 上时间相同，显示端按主机去重 |
| `cpu` | 0 至 100 的百分比，缺差分基线时为 `null` |
| `memoryUsed`、`memoryTotal` | 字节整数，总量大于零，已用量不超过总量 |
| `down`、`up` | 收、发字节每秒的非负整数，缺差分基线时为 `null` |

1. **同步**　首次认证唤起共享采集。每条新通道等下一次成功采样，在一帧内取得当前状态。已同步通道继续接收机器更新，同轮的全量与机器帧使用相同序号。Magpie 读取不阻塞首帧。每种内容只编码一次，每条连接独立排队，最多等待 5 帧，写满时中止该连接。
2. **顺序**　`seq` 是主机进程内的整数序号。首份快照建立基线，此后每条状态消息加一。各通道分别合并，禁止跨通道拼接。缺基线、序号不连续或同通道新机器帧的 `at` 未递增时断开重连。`screen`、握手、撤销、错误和 WebSocket 控制帧不参与编号。
3. **接管**　候选通道须已认证、具备完整基线、未过期，机器时间晚于当前显示值，或同一机器时间且序号不落后。先比较 `at`，主机重启后新样本可建立新序列。优先 USB。另一条链路追平前不接管。两路共用 60 秒历史，相同 `at` 只更新通道、主机名或摘要。
4. **过期**　Android [每 5 秒发送 WebSocket 心跳](../android/app/src/main/java/com/yakun/nook/connection/NookSocket.kt)。仅收到新机器帧能续期，按本机单调收帧时间计，超过 5 秒未更新的通道退出候选并重连。mDNS 丢失通知不关闭仍在更新的连接。全部通道不可用时保留最后读数和时间，标明离线。

空值只在协议明确允许时出现。缺字段和非法值是协议错误。只有当前通道的新 `screen` 事件可以触发联动。

### 摘要更新

主机启用共享后每分钟查一次所需接口。每次读取结束发送一条 `ai` 消息，`checkedAt` 是本轮完成时间，失败也推进。它不参与机器样本排序。两组分别比较，数值与来源时间相同的组只发 `null`。两组都未变时仍可确认采集在继续。

| 更新组 | 值为 `null` | 值为对象 |
| --- | --- | --- |
| `ledger` | 沿用原用量 | 用必填的 `total`、`providers` 替换整组 |
| `quotas` | 沿用原额度 | 用必填的 `accounts` 替换整组，比较包含 `readAt` 和各窗口 |

组内字段含义与完整摘要一致。已授权的字段从有值变为不可用时，必须在组对象中显式传该字段为 `null`。例如 `"quotas":{"accounts":null}` 清空额度，`"quotas":null` 保留额度。首次查询失败时，采集中原本为空的字段随 `checkedAt` 变为非空而显示不可用。共享范围只能由 `sharing` 或完整快照替换，不能由增量扩大。

### AI 摘要

```mermaid
flowchart TD
    A{"完整摘要 ai 为 null？"} -->|是| B["共享已关闭，清除这台主机的摘要"]
    A -->|否| C{"对应的共享开关已开启？"}
    C -->|否| D["此项为 null，不展示"]
    C -->|是| E{"checkedAt 为 null？"}
    E -->|是| F["此项为 null，显示采集中"]
    E -->|否| G{"此项的值"}
    G -->|null| H["本轮读取失败，显示不可用"]
    G -->|空数组| I["读取成功，暂无数据"]
    G -->|有值| J["展示实际数据，保留零值"]
```

`ai` 非空时以下字段全部必填。每台主机独立设置共享范围，对其所有已配对屏幕生效。变更后按新范围重新采集，显示端用 sharing 替换该主机的摘要，不沿用已取消共享的内容。

| 字段 | 类型与语义 |
| --- | --- |
| `source` | 数据源名称，当前为 `Magpie` |
| `checkedAt` | 本轮查询完成时间，Unix 毫秒整数，失败也记录。按当前范围首次查询尚未完成时为 `null` |
| `shareTotal`、`shareProviders`、`shareQuotas` | 布尔值，分别控制 `total`、`providers`、`accounts`。至少一项为真，全部关闭时直接发送 `ai: null` |
| `total` | 所选主机的今日总用量对象或 `null`，覆盖账本中全部渠道、服务商和 Agent |
| `providers` | 服务商分项数组或 `null`。每项含服务商标识 `provider` 和用量对象 `usage`，同一数组中服务商标识唯一 |
| `accounts` | 已获准共享的订阅数组或 `null`。每项含匿名编号 `id`（16 位小写十六进制，在数组内唯一）、服务商标识 `provider`、额度原始读取时间 `readAt`（Unix 毫秒或 `null`）和 `windows` |
| `accounts[].windows` | 额度窗口数组。单个账号额度不可用时为 `null`。每个窗口含名称 `name`、剩余百分比 `remaining`（0 至 100）和重置时间 `resetsAt`（Unix 毫秒或 `null`） |

`total` 与 `providers[].usage` 的五个字段均为非负整数。`totalTokens` 等于 `input`（输入）、`output`（输出）、`cached`（缓存读写合计）之和，`calls` 为调用次数。服务商分项与每个账号的额度独立。取数和隐私边界见[订阅额度与今日用量](PRODUCT.md#订阅额度与今日用量)。
