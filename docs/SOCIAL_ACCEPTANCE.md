# pTp 3.0.0 · 社交聊天功能验收记录

## 结论

已在局域网文件互传之上完成社交聊天扩展：多设备互联、选择接收对象（群聊广播 / 指定成员私聊）、
文本与语音消息、会话列表与本地持久化。各阶段均通过 git 独立提交，测试与构建全部通过。

## 一、Git 提交记录（每步可追溯）

| 提交 | 阶段 |
|---|---|
| `b659661` | feat(social) 基础层：数据模型、协议编解码、JSON 存储 + 单测 + 设计文档 |
| `ea5d679` | feat(social) 网络核心：hub 服务器 / 客户端 / 控制器 + 多 socket 集成测试 |
| `1b2dd05` | feat(social) 语音：录制/播放封装、权限、纯逻辑单测 |
| `3ef35a7` | feat(social) UI：会话列表 / 对象选择 / 聊天室 + 首页入口 |
| 本次 | docs/版本：3.0.0 文档与验收 |

## 二、功能对照

| 需求 | 实现 | 依据 |
|---|---|---|
| 多台设备互联 | Wi-Fi Direct 组网，GO 为 hub，成员 TCP 接入（端口 8896） | `ChatServer` / `ChatClient` / `ChatController` |
| 选择接收对象 | 成员选择页：群聊广播（targetId 空）或指定成员私聊（targetId=成员 id） | `MemberPickerActivity` / `ChatProtocol` 路由 |
| 群组聊天 | hub 广播给全体成员；成员加入/退出更新成员表 | `ChatServer.route()` / `MEMBERS` 帧 |
| 语音 | MediaRecorder 录制 AAC/M4A → 协议附件传输 → MediaPlayer 播放，最长 60s | `VoiceRecorder` / `VoicePlayer` / `VoiceFiles` |
| 会话持久化 | `filesDir/chat_messages.json`，按会话派生列表与未读数 | `ChatStore` |
| 混淆压缩下的可靠性 | R8 + 资源压缩后 release 构建通过 | `assembleRelease` |

## 三、测试结果

- **单元测试：40 项全部通过**（原有 29 + 社交 11）
  - `ChatProtocolTest`：JOIN/TEXT/VOICE/MEMBERS/PING 往返，含中文与语音字节一致性
  - `ChatStoreTest`：持久化重载、会话派生与成员名映射
  - `ChatNetworkTest`：本机 hub + 2 客户端，验证成员同步、群聊广播、私聊定向、发送方不回环
  - `VoiceFilesTest`：时长格式化、大小校验、文件路径命名
- **Lint：0 错误**
- **构建：`assembleDebug` / `assembleRelease` 均通过**

## 四、已知限制与待确认

1. **真实多设备联调**：hub/client 逻辑已用本机多 socket 验证，但 Wi-Fi Direct 真机组网需在有 3 台以上设备时实测。
2. **身份标识**：以设备名作为 id，若两台设备重名会冲突；正式产品建议引入固定 UUID。
3. **语音为消息而非实时通话**：目前是「录音-发送-播放」，不是双向实时语音通话；如需实时对讲需新增音频流采集与播放管线。
4. **hub 隐私过滤**：hub 仅记录自己参与的会话，不落盘他人私聊内容（已在 `ChatController.onFrame` 过滤）。
5. **聊天记录未加密**：存于本地 JSON；如需端到端加密聊天内容，可复用现有 `Crypto` 构件扩展。

## 五、端口与协议

- 社交端口 `8896`，与文件传输端口 `8894` 分离，互不干扰。
- 帧类型：JOIN(1) / MEMBERS(2) / TEXT(3) / VOICE(4) / LEAVE(5) / PING(6)。

---
*本文档由 AI 生成，记录功能改造与验收结果，供开发者复核。*
