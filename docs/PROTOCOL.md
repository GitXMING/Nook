# Nook 通信协议 v2

主机与 Android 显示端只使用 v2。每台显示设备单独配对，同一设备与同一主机之间的 USB、Wi-Fi 通道共用一份授权。[任意主机的用量统计](../.agents/notes/proposed/usage-sources.md)和[分频推送](../.agents/notes/proposed/host-efficiency.md)仍在规划中。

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
        M-->>T: 后续 snapshot 与独立的 screen 事件
        opt 主机撤销这台设备
            M->>T: revoked，断开该设备的全部通道
            T->>T: 移除这台电脑的配对
        end
    end
```

## 通道和身份

- 两种路径使用同一个 `wss://nook.local:48231/` 服务。USB 通过 [ADB 设备跟踪与逐台转发](PRODUCT.md#usb-发现与转发)连接 Android 回环地址，Wi-Fi 通过 Bonjour `_nook._tcp.` 发现局域网地址。每条通道都要单独认证。
- 使用 UTF-8 JSON 文本消息，每条含整数 `v = 2` 和字符串 `type`。两端拒绝其他版本。Android 先验证证书、主机名和 `hostId`，只向证书身份一致的主机发送已保存的令牌。证书变更视为新主机。
- `hostId` 是 TLS 叶证书 DER 的 SHA-256 小写十六进制。Android 每次申请配对生成随机 32 字节 `token`，编码为 64 位小写十六进制。两端显示 `SHA256(UTF8(hostId + token))` 的小写十六进制前 8 位。用户在托盘、管理窗口或本机命令行核对后授权。比对码只用于本次确认。
- [Protocol.ReadRequestAsync](../host/Nook.Core/Network/Protocol.cs) 接收最多 1024 字节的请求，可跨帧。每条连接只接受一条 `pair` 或 `auth`。[NookServer.ReceiveAsync](../host/Nook.Core/Network/NookServer.cs) 拒绝后续客户端业务消息并关闭该连接。未认证通道不接收遥测数据。

## 消息

| 方向 | type | 其余字段和语义 |
| --- | --- | --- |
| 主机 → 显示端 | `hello` | `hostId`、主机显示名 `name`、`kind` 为 `mini`（Mac mini）、`mac`（其他 Mac）或 `host`（Windows、Linux） |
| 显示端 → 主机 | `pair` / `auth` | 必填 `token` 和 `model`。前者为新申请或本机已保存的凭据，后者为去掉首尾空白的 Android `Build.MODEL`，长度 1–128 个 UTF-16 代码单元，禁止控制字符、U+2028 和 U+2029 |
| 主机 → 显示端 | `paired` | 本次配对已确认。已有凭据的普通重连不发送此消息 |
| 主机 → 显示端 | `snapshot` | 每秒完整快照，详见[快照口径](#快照口径)。新通道收到首份有效快照才参与选择 |
| 主机 → 显示端 | `screen` | `awake` 为布尔值。仅传新事件，不缓存重放。首份快照前收到的事件会被忽略，仅选中主机的当前通道有联动权 |
| 主机 → 显示端 | `revoked` | 无额外字段。主机已撤销该授权，或 `auth` 提交的令牌摘要未匹配到授权。显示端移除对应主机并提示可重新添加 |
| 主机 → 显示端 | `error` | `message` 为用户可读的简短原因，失败连接关闭。保留现有配对 |

## 设备授权与撤销

1. **申请**　主机按比对码区分待确认请求。已授权的令牌和重复的待确认比对码会被拒绝。申请等待确认的时限为 2 分钟。批准一台设备只新增一份授权，其余设备的通道继续工作。
2. **管理**　[ServerIdentity](../host/Nook.Core/Network/ServerIdentity.cs) 为每份授权分配本机唯一的 8 位小写十六进制编号，按 `SHA256(UTF8(token))` 核验凭据。设备编号只用于本机管理。显示名默认取 `model`，认证成功后更新型号，保留自定义别名。编号、别名、型号、IP 和 USB 传输编号都不能用于认证。
3. **在线**　[NookServer.Connections](../host/Nook.Core/Network/NookServer.cs) 按授权编号统计已认证通道。一个编号有任一活动通道即计 1 台在线设备。待确认请求不计入已配对或在线数量。两台设备中，一台使用双通道、另一台只用 Wi-Fi，合计 2 台在线、3 条通道。各设备收到相同的完整快照，不能通过 WSS 管理主机或订阅单独字段。
4. **撤销**　电脑按设备编号删除授权，停止向其分发数据并向该设备的各活动通道发送 `revoked` 后关闭连接。离线设备以旧凭据重连时也会收到 `revoked`。[HostConnections](../android/app/src/main/java/com/yakun/nook/connection/HostConnections.kt) 只删除对应主机的配对，断开与它的所有通道并忽略旧连接迟到的消息。普通断线保留授权。Android 主动移除一台电脑只清理本机记录，电脑上的授权由电脑用户单独撤销。

### 本机存储与升级

Android 沿用 [PairingStore](../android/app/src/main/java/com/yakun/nook/connection/PairingStore.kt) 的加密记录，密钥由 Android Keystore 保护。电脑保留 `identity.pfx` 中的证书身份，授权列表只读写 `displays.json`，每条含 `id`、令牌摘要 `hash`、`model` 和可空的 `alias`。禁止将令牌、配对码或私钥写入日志。

升级时两端一起更新。若需保留原授权，应在主机停机时一次性迁入授权列表，再启动新版主机。运行时不读取旧授权文件。未迁入的令牌无法通过认证，设备需重新配对。

## 快照口径

| 字段 | 类型与单位 |
| --- | --- |
| `at` | Unix 毫秒整数。同一次采样在 USB 和 Wi-Fi 上时间相同，显示端按主机去重 |
| `cpu` | 0 至 100 的百分比，缺差分基线时为 `null` |
| `memoryUsed`、`memoryTotal` | 字节整数，总量大于零，已用量不超过总量 |
| `down`、`up` | 收、发字节每秒的非负整数，缺差分基线时为 `null` |
| `codex` | 仅 `mini` 发送。包含 `accounts` 和 `today`。某一读取失败时只有该项为 `null` |
| `accounts[]` | 本地别名 `name`、额度读取时间 `readAt`（Unix 毫秒）、实际窗口数组 `windows`。空数组表示没有结果 |
| `windows[]` | 窗口名称 `name`、剩余百分比 `remaining`（0 至 100）、重置时间 `resetsAt`（Unix 毫秒或 `null`） |
| `today` | `totalTokens` 为今日总量，等于 `input`（输入）、`output`（输出）、`cached`（缓存读写合计）三项之和。`calls` 为调用次数。均为非负整数，覆盖 Mac mini 的 Magpie 今日所有渠道、供应商和 Agent |

认证通过后等待下一次成功采样。主机每秒采集一次机器指标，每轮将完整快照编码一次，分发给所有已认证连接。Mac mini 每 60 秒读取一次 Magpie，即使用量没变，最近的摘要也会随每秒快照发送。屏幕事件独立发送。

USB 和 Wi-Fi 可同时接收快照，各自保存最近的有效值。显示端按主机和采样时间去重，两条链路共用一份历史。只有已认证且已收到合法快照的通道可接管。Android 端[每 5 秒发送 WebSocket 心跳](../android/app/src/main/java/com/yakun/nook/connection/NookSocket.kt)。收到心跳响应不能延长快照有效期，超过 5 秒没有新快照的通道退出候选。mDNS 的服务丢失通知不关闭仍在更新的连接。

空值只在上表明确允许时出现。缺字段和非法值是协议错误。中断时保留最后的有效时间和读数并标明离线。快照永远不能触发屏幕控制。数据源细节见 [Magpie 口径](PRODUCT.md#codex-额度与今日总用量)。
