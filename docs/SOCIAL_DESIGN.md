# pTp 社交功能设计（局域网群组聊天）

## 1. 目标与范围

在既有「局域网文件互传」能力之上，新增面向多台设备的社交聊天：

- **多设备互联**：复用 Wi-Fi Direct 组网，Group Owner（GO）作为中心节点（hub），其余设备作为成员接入，形成星型网络。
- **选择接收对象**：发送时可选「群聊（全体）」或「私聊（指定成员）」。
- **群组聊天**：全体成员消息广播，成员加入/离开有系统消息提示。
- **语音消息**：录制音频作为消息附件发送，可播放；非实时通话。
- **会话持久化**：聊天记录本地 JSON 存储，会话列表展示最后一条消息与未读数。

**技术边界**：仅局域网（无互联网服务器、无账号体系、无离线推送）。身份用设备 ID（`deviceName` + 随机后缀），人数上限由 Wi-Fi Direct group 能力约束（通常 ≤ 8 台）。

## 2. 架构

```
设备 A (GO)                      设备 B (成员)        设备 C (成员)
┌────────────────┐              ┌────────────┐       ┌────────────┐
│ ChatServer     │◄── TCP ──────│ ChatClient │       │ ChatClient │
│  (多客户端 hub)│◄── TCP ────────────────────────────│            │
│ 路由/广播/成员表│              └────────────┘       └────────────┘
└───────┬────────┘
        │ 收发事件
┌───────▼────────┐   ┌──────────────┐   ┌──────────────────┐
│ ChatController │──▶│ ChatStore    │   │ VoiceRecorder /  │
│ (会话/消息流)  │   │ (JSON 持久化)│   │ VoicePlayer      │
└───────┬────────┘   └──────────────┘   └──────────────────┘
        │ StateFlow
┌───────▼────────┐ ┌──────────────┐ ┌──────────────────┐
│ ConversationList│ │ ChatActivity │ │ MemberPicker     │
└────────────────┘ └──────────────┘ └──────────────────┘
```

- 复用 `P2pHelper` 的组网结果：GO 启动 `ChatServer`；成员用 GO 地址启动 `ChatClient`。
- 与现有 `TransferController` 的文件传输并存，互不干扰（不同端口、不同连接）。

## 3. 消息协议（简化二进制帧，DataStream）

端口：`8896`（区别于文件传输 8894）。

| 类型 | 值 | 载荷 |
|---|---|---|
| JOIN | 1 | deviceId + deviceName |
| MEMBERS | 2 | 成员数 + 每个成员(id, name) |
| TEXT | 3 | msgId + fromId + fromName + targetId(空=群) + 文本 + 时间戳 |
| VOICE | 4 | msgId + fromId + fromName + targetId + 时长 + 音频长度 + 音频字节 + 时间戳 |
| LEAVE | 5 | deviceId |
| PING | 6 | 心跳（保活） |

**路由规则**：hub 收到 TEXT/VOICE，`targetId` 为空则广播给其他所有成员；否则仅投递给目标成员。发送方本地立即落库，不回环。

## 4. 数据模型

- `Member(id, name, address)`：群成员。
- `ChatMessage(id, conversationId, senderId, senderName, type, text, voicePath, durationMs, timestamp, outgoing)`：一条消息。`conversationId` 为 `group` 或私聊对象 id。
- `Conversation(id, name, isGroup, lastMessage, lastTimestamp, unread)`：会话列表项。

存储：`filesDir/chat_messages.json`（与 `transfers.json` 分离），启动加载，变更落盘。语音文件存 `received/chat_voice/`。

## 5. 实施步骤（每步一次 git 提交）

1. `feat(social)`：数据模型 + JSON 存储 + 协议帧 + 单元测试
2. `feat(social)`：hub / client / controller 多设备网络核心 + 集成测试
3. `feat(social)`：语音录制/播放 + 权限
4. `feat(social)`：UI（会话列表/聊天室/成员选择）+ 首页入口
5. `docs`：README / 验收记录 / 版本标签

## 6. 测试策略

- 协议编解码、消息路由、存储序列化：JVM 单元测试。
- 多客户端收发与私聊/群聊路由：本机多 socket 集成测试（hub + 2~3 client）。
- 真机 Wi-Fi Direct 多设备联调：需设备，列入交付说明。
