# pTp 3.0.1 · 社交聊天缺陷修复记录

## 结论

3.0.0 社交功能在真机联调中发现 4 类缺陷，均已定位根因并修复。修复后单元测试增至 **47 项全部通过**，`assembleDebug` / `assembleRelease` 构建通过。

## 一、问题与根因

| # | 用户反馈 | 根因 | 严重度 |
|---|---|---|---|
| 1 | 一台发消息另一台收不到；发消息的手机连自己的消息也看不见 | ① `ChatClient.send` 只写 socket，不回调 `onFrame` 记录本地，导致「成员」发消息本地不落库、界面不可见（hub 的 `publishFromSelf` 有记录，故群主正常）；② `ChatClient.connect` 连接失败后不重试，且 `becomeClient` 的 `if (client != null) return` 阻止重连——hub 就绪晚于客户端时客户端永久失联 | 致命 |
| 2 | 缺少断开方法，切换连接有残留 | 无显式断开入口；`TransferController.disconnect` 未清理 `connectedPeer`、未停社交 hub/client、未清空组网状态 | 高 |
| 3 | 聊天记录不保持（退出界面内容消失） | `ChatStore.conversations` 把会话 id 误写为「最后一条消息的 id」（应为 `conversationId`），导致从会话列表点进去 `history(conversationId)` 查不到历史 | 高 |
| 4 | 连接问题太多 | 客户端连接无重试；身份标识用可变的「设备名」作 id，改名后旧消息对不上、重名冲突 | 高 |

## 二、修复内容

| 修复 | 文件 | 说明 |
|---|---|---|
| client 发送本地记录 | `ChatController.dispatch` | 走 client 分支时发送后额外 `onFrame(frame)`，自己发的消息即时落库可见 |
| 连接重试 | `ChatClient` | `connectWithRetry()`：最多 5 次、超时 3s、间隔 1s；`becomeClient` 对「存在但未连上」的 client 主动重连 |
| 会话 id 修正 | `ChatStore.conversations` | `Conversation(m.conversationId, ...)` |
| 稳定设备 id | `SettingsStore` / `ChatController` | 新增持久化 `deviceId`（UUID），聊天身份用 `deviceId`，展示名仍用 `deviceName`，改名/重名不再影响 |
| 显式断开 + 清理 | `ChatController` / `TransferController` | 新增 `ChatController.disconnect()`；`TransferController.disconnect` 停社交 hub/client、清 `connectedPeer`、清空组网状态 |
| 断开入口 | `HomeActivity` + 布局 + 文案 | 连接状态下显示「断开」按钮，一键断开并清理 |

## 三、测试结果

- **单元测试：47 项全部通过**（原 40 + 新增 7）
  - `social.net.ChatProtocolTest`：TEXT/JOIN/MEMBERS/VOICE 帧往返、空流返回 null（5 例）
  - `social.data.ChatStoreTest`：会话 id 用 conversationId、按会话过滤历史（2 例）
- **构建：`assembleDebug` / `assembleRelease` 均通过**

## 四、版本

- 版本 `3.0.0 → 3.0.1`（versionCode 7 → 8）
- 提交与标签见 `git log` / `git tag`

---

*本文档由 AI 生成，记录缺陷修复与验收结果，供开发者复核。*
