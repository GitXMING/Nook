# Nook 通信协议 v1

本文描述当前两端使用的版本。后续保留 WebSocket over TLS 和版本化 JSON。[多设备授权](../.agents/notes/proposed/multi-display.md)、[任意主机的用量统计](../.agents/notes/proposed/usage-sources.md)和[分频推送](../.agents/notes/proposed/host-efficiency.md)仍在规划中。

```mermaid
sequenceDiagram
    participant T as 平板
    participant M as 主机
    T->>M: 连接 WSS 并取得证书
    M->>T: hello
    T->>T: 核对证书摘要与 hostId
    alt 首次添加且用户点选
        T->>M: pair
        Note over T,M: 两端显示比对码，在主机确认
        M->>T: paired
    else 已保存相同证书身份
        T->>M: auth
    end
    opt 首份快照前检测到显示器状态变化
        M-->>T: screen
        T->>T: 新通道尚未接管，忽略该事件
    end
    M->>T: 下一次成功采样后发送 snapshot
    M-->>T: 后续 snapshot 与单独的 screen 事件
```

## 通道和身份

- 两种路径使用同一个 `wss://nook.local:48231/` 服务。USB 通过 `adb reverse` 连接平板回环地址，Wi-Fi 通过 Bonjour `_nook._tcp.` 发现局域网地址。名称和地址只用于展示、寻址。
- 文本帧使用 UTF-8 JSON，每帧含整数 `v = 1` 和字符串 `type`。两端拒绝不支持的版本。首次连接先验证证书、主机名和 `hostId`，未知身份仅可进入配对。配对前不得下发遥测数据。
- `hostId` 是 TLS 叶证书 DER 的 SHA-256 小写十六进制。平板每次申请配对生成随机 32 字节 `token`，编码为 64 位小写十六进制。两端显示 `SHA256(UTF8(hostId + token))` 的十六进制前 8 位。用户在托盘菜单或本机命令行核对后授权。比对码不作为重连凭据。
- 平板只向已核实的同一证书身份发送保存的令牌。证书变更视为新身份。持久化时保护密钥，禁止将令牌写入日志。平板移除主机会清理本地授权记录，主机侧撤销独立处理。

| 方向 | type | 其余字段和语义 |
| --- | --- | --- |
| 主机 → 平板 | `hello` | `hostId`、显示名 `name`、`kind` 为 `mini`（Mac mini）、`mac`（其他 Mac）或 `host`（Windows、Linux） |
| 平板 → 主机 | `pair` / `auth` | `token` 为新申请或本机已保存的凭据 |
| 主机 → 平板 | `paired` | 本次配对已确认。已有凭据的普通重连不发送此消息 |
| 主机 → 平板 | `snapshot` | 每秒完整快照，字段见下表。新通道收到首份有效快照才参与选择 |
| 主机 → 平板 | `screen` | `awake` 为布尔值。仅传新事件，不缓存重放。仅选中主机的当前通道有联动权 |
| 主机 → 平板 | `error` | `message` 为用户可读的简短原因，失败连接关闭 |

每条连接只接受一条 `pair` 或 `auth` 业务请求。[NookServer.ReceiveAsync](../host/Nook.Core/Network/NookServer.cs#L180) 在握手后收到新的客户端业务消息会关闭该连接。v1 没有按组件订阅的指令。主机只保存一台平板的授权，批准另一台会替换授权并断开原平板的全部通道。

## 快照口径

| 字段 | 类型与单位 |
| --- | --- |
| `at` | Unix 毫秒整数。同一次采样在 USB 和 Wi-Fi 上时间相同，平板按主机去重 |
| `cpu` | 0 至 100 的百分比，缺差分基线时为 `null` |
| `memoryUsed`、`memoryTotal` | 字节整数，总量大于零，已用量不超过总量 |
| `down`、`up` | 收、发字节每秒的非负整数，缺差分基线时为 `null` |
| `codex` | 仅 `mini` 发送。包含 `accounts` 和 `today`。某一读取失败时只有该项为 `null` |
| `accounts[]` | 本地别名 `name`、额度读取时间 `readAt`（Unix 毫秒）、实际窗口数组 `windows`。空数组表示没有结果 |
| `windows[]` | 窗口名称 `name`、剩余百分比 `remaining`（0 至 100）、重置时间 `resetsAt`（Unix 毫秒或 `null`） |
| `today` | `totalTokens` 为今日总量，等于 `input`（输入）、`output`（输出）、`cached`（缓存读写合计）三项之和。`calls` 为调用次数。均为非负整数，覆盖 Mac mini 的 Magpie 今日所有渠道、供应商和 Agent |

认证通过后等待下一次成功采样。主机每秒采集一次机器指标，每轮将完整快照编码一次，分发给所有已认证连接。Mac mini 每 60 秒读取一次 Magpie，即使用量没变，最近的摘要也会随每秒快照发送。屏幕事件独立发送。

USB 和 Wi-Fi 可同时接收快照，各自保存最近的有效值。平板按主机和采样时间去重，两条链路共用一份历史。只有已认证且已收到合法快照的通道可接管。平板端[每 5 秒发送 WebSocket 心跳](../android/app/src/main/java/com/yakun/nook/connection/NookSocket.kt#L50)。收到心跳响应不能延长快照有效期，超过 5 秒没有新快照的通道退出候选。mDNS 的服务丢失通知不关闭仍在更新的连接。

空值只在上表明确允许时出现。缺字段和非法值是协议错误。中断时保留最后的有效时间和读数并标明离线。快照永远不能触发屏幕控制。数据源细节见 [Magpie 口径](PRODUCT.md#codex-额度与今日总用量)。
