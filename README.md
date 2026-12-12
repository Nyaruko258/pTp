# pTp · 局域网 / P2P 文件互传

基于 Android 原生（Kotlin）的局域网互传 App：Wi-Fi Direct 发现设备，TCP 长连接传文本与文件，
支持**断点续传**、SHA-256 完整性校验、传输历史持久化和前台服务保活。

## 功能一览

- **设备发现与连接**：Wi-Fi Direct（`WifiP2pManager`）搜索、连接、组主/组员自动分工
- **文本消息**：输入即发，对端实时显示
- **文件传输**：系统文件选择器选文件，分块传输，进度/速度可见
- **断点续传**：接收方落 `.part` 文件，重连后按已有长度回传偏移，发送方 `seek` 继续
- **完整性校验**：发送前算 SHA-256，收完比对，详情页可再次校验
- **传输历史**：JSON 文件持久化，列表 → 详情，可清空
- **推荐排序**：按收藏、最近传输、历史成功次数给设备打分排序
- **端到端加密**：EC-DH 密钥交换 + 配对码人工核对 + AES-CTR 流加密
- **群聊社交（v3.0.0 新增）**：多台设备互联，选择接收对象（群聊广播 / 指定成员私聊），
  文本与语音消息，会话列表与未读提示，聊天记录本地持久化。详见 `docs/SOCIAL_DESIGN.md`

## 界面（≥4，含列表 → 详情）

| # | 界面 | 说明 |
|---|------|------|
| 1 | 首页 `HomeActivity` | 设备列表（推荐排序）、连接状态、搜索、权限提示条、入口按钮 |
| 2 | 传输面板 `TransferActivity` | 发文本、发文件、进度条、实时日志 |
| 3 | 传输历史 `HistoryActivity` | 记录列表（加载/空/错误态） |
| 4 | 传输详情 `TransferDetailActivity` | 单条记录完整信息 + 重新校验 |
| 5 | 设置 `SettingsActivity` | 设备名、自动接收、接收目录、清空历史 |
| 6 | 会话列表 `ConversationListActivity` | 群聊/私聊会话、未读徽章、连接状态 |
| 7 | 对象选择 `MemberPickerActivity` | 选择群聊或某位成员私聊 |
| 8 | 聊天室 `ChatActivity` | 消息气泡、文本输入、语音录制与播放 |

导航：历史列表 → 点击 → 详情；首页 → 传输面板 / 群聊 / 历史 / 设置。

### 群聊使用

1. 多台设备都安装 v3.0.0，各自在首页点「搜索设备」并连接到同一组（一台作为组主/中心节点）
2. 任一台设备首页点「群聊」→「发起聊天」
3. 点「群聊 · 发给全体成员」广播，或点某个成员发送私聊
4. 聊天室中可输入文本；点「语音」开始录音，再点一次发送（最长 60 秒，需麦克风权限）

## 验收点对照

| 要求 | 实现 |
|---|---|
| ≥4 个界面，列表 → 详情 | 5 个 Activity，`HistoryActivity` → `TransferDetailActivity` |
| 数据持久化 | `TransferStore`（JSON 文件，`filesDir/transfers.json`）+ `SettingsStore`（SharedPreferences） |
| 硬能力：后台任务 | `TransferService` 前台服务（`dataSync`），传输期间常驻并显示进度通知 |
| 协程 + ViewModel | 5 个 ViewModel（`viewModelScope` + `StateFlow`），IO/主线程分离，无 View 泄漏 |
| 权限 + 降级 | `PermissionHelper`；拒绝「附近设备」时给出系统设置引导，通知权限拒绝不影响传输 |
| 自定义业务逻辑 | `TransferPlanner`（分块、续传偏移、ETA、退避）、`PeerRanker`（推荐评分）、`HashUtil` |
| 加载/空/错误态 | `StateOverlay` 统一组件，首页/历史/详情均有对应状态 |
| Git 记录 | 20+ 次提交，按 data/domain/net/ui/test/docs 分层提交 |

## 架构

```
com.example.ptp
├── HomeActivity           首页
├── MyApp / AppContainer   应用级依赖容器（单例）
├── data/                  记录模型 + JSON 存储 + 设置存储
├── domain/                TransferPlanner / PeerRanker / HashUtil（纯 Kotlin，可单测）
├── net/                   TransferController（中枢）+ TransferService（前台服务）
├── composition/           P2pTransfer（协议）、Peer、PeerAdapter
├── helper/                P2pHelper（Wi-Fi Direct）、PermissionHelper
├── object/                P2pReceiver（广播）、PeerStore（状态缓存）
└── ui/                    home / transfer / history / detail / settings / common
```

数据流：`P2pReceiver` → `PeerStore`（StateFlow）→ `TransferController` → `P2pTransfer`；
UI 通过 ViewModel 订阅 `StateFlow`，传输结果写入 `TransferStore` 并驱动历史/详情。

## 传输协议（支持断点续传）

一条 TCP 连接，全双工，帧格式：

| 帧 | 内容 |
|---|---|
| TEXT | 长度 + UTF-8 文本 |
| FILE_OFFER | 文件名 + 大小 + SHA-256 |
| FILE_CHUNK | 偏移 + 长度 + 数据 |
| FILE_DONE | — |
| RESUME | 接收方回报续传偏移 |

流程：发送方 `FILE_OFFER` → 接收方检查 `<name>.part` 长度并回 `RESUME(offset)` →
发送方 `seek(offset)` 继续发 `FILE_CHUNK` → `FILE_DONE` → 接收方校验 SHA-256 →
通过则把 `.part` 改名为正式文件。

## 构建与运行

- JDK 17+；`gradle.properties` 中通过 `org.gradle.java.home` 指向本机 JDK
- 调试包：`./gradlew :app:assembleDebug`
- 单元测试：`./gradlew :app:testDebugUnitTest`
- 静态检查：`./gradlew :app:lintDebug`
- 正式包：`./gradlew :app:assembleRelease`（默认未签名，产物在 `app/build/outputs/apk/release/`）

### 发布签名

正式上架需要使用你自己的密钥库，切勿提交私钥：

1. 将 `keystore.properties.example` 复制为 `keystore.properties`，填入密钥库路径与密码
2. 生成密钥库示例：
   `keytool -genkeypair -v -keystore release.jks -alias ptp-release -keyalg RSA -keysize 2048 -validity 10000`
3. `keystore.properties`、`*.jks`、`*.keystore` 已在 `.gitignore` 中忽略
4. 配置后再次执行 `./gradlew :app:assembleRelease` 即产出已签名 APK

**使用方式**：两台设备都安装后，首页点「搜索设备」→ 点列表里的对端 → 对端弹出连接确认点「连接」，
状态变为「已连接（组主/组员）」后进入传输面板互发文本与文件；首次连接需双方核对 6 位配对码。

## 测试

- `P2pTransferTest`：本机回环跑两个实例，验证文本与 256KB 文件往返、字节一致
- `TransferPlannerTest`：分块上下界、续传偏移、ETA、退避、格式化
- `PeerRankerTest`：收藏优先、最近传输加权、失败记录不计分
