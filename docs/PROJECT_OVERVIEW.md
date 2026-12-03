# pTp · 项目介绍

> 一款基于 Android 原生（Kotlin）的**局域网 / P2P 文件互传**应用。
> 通过 Wi-Fi Direct 发现附近设备，建立 TCP 长连接，双向传输文本与文件，
> 支持**断点续传**、**SHA-256 完整性校验**、**传输历史持久化**与**前台服务保活**。

---

## 1. 一句话定位

不依赖公网、不依赖账号、不经过第三方服务器，两台设备在**同一局域网内**点对点直连互传。
核心场景是「没有流量 / 不想走云盘 / 需要离线快速传大文件」时的工具型 App。

## 2. 核心功能

| 能力 | 说明 |
|---|---|
| 设备发现与连接 | `WifiP2pManager` 搜索附近设备，自动协商「组主 / 组员」，组主监听端口、组员主动连接 |
| 文本消息 | 输入即发，对端实时显示，双向全双工 |
| 文件传输 | 系统文件选择器选文件，分块发送，进度 / 百分比实时可见 |
| 断点续传 | 接收方落 `.part` 临时文件，重连后按已有长度回传偏移，发送方 `seek` 续传 |
| 完整性校验 | 发送前计算 SHA-256，收完比对；详情页可重新校验 |
| 传输历史 | JSON 文件持久化（`filesDir/transfers.json`），列表 → 详情，可删除 / 清空 |
| 推荐排序 | 按收藏、最近传输、历史成功次数给设备打分排序 |
| 前台服务 | `dataSync` 类型前台服务 + 进度通知，切后台 / 锁屏不被回收 |
| 演示模式 | 本机 `127.0.0.1` 回环，无需第二台设备、无需权限即可走通收发全流程 |

## 3. 技术栈

- **语言 / UI**：Kotlin，XML 布局 + `RecyclerView`（`ListAdapter` + `DiffUtil`）
- **架构**：MVVM（`ViewModel` + `StateFlow` + `viewModelScope`），应用级依赖容器（手写 DI）
- **网络**：Wi-Fi Direct（Android `WifiP2pManager`）+ 原生 `Socket` / `ServerSocket`（TCP）
- **并发**：Kotlin 协程（IO / Main 线程分离，`Mutex` 保护写帧）
- **持久化**：`org.json` 写 JSON 文件（历史）+ `SharedPreferences`（设置 / 收藏）
- **构建**：Gradle Kotlin DSL + Version Catalog，AGP 9.5.1，`compileSdk 37`，`minSdk 33`

## 4. 架构分层

```
com.example.ptp
├── HomeActivity            首页（入口）
├── MyApp / AppContainer    应用级依赖容器（单例）
├── data/                   传输记录模型 + JSON 存储 + 设置存储
├── domain/                 TransferPlanner / PeerRanker / HashUtil（纯 Kotlin，可单测）
├── net/                    TransferController（中枢）+ TransferService（前台服务）
├── composition/            P2pTransfer（协议与传输通道）+ Peer + PeerAdapter
├── helper/                 P2pHelper（Wi-Fi Direct）+ PermissionHelper
├── object/                 P2pReceiver（广播）+ PeerStore（状态缓存）
└── ui/                     home / transfer / history / detail / settings / common
```

分层原则：**domain 层是纯 Kotlin 业务逻辑，零 Android 依赖**，因此可以用 JVM 单元测试直接覆盖；
`net` / `composition` 负责协议与连接；`data` 负责持久化；`ui` 只做展示与交互。

**数据流**：
`P2pReceiver`（广播）→ `PeerStore`（StateFlow）→ `TransferController` → `P2pTransfer`（TCP）。
UI 通过 `ViewModel` 订阅 `StateFlow`，传输结果写入 `TransferStore` 并驱动历史 / 详情。

## 5. 传输协议（支持断点续传）

一条 TCP 连接，全双工，基于 `DataInputStream` / `DataOutputStream` 的帧协议：

| 帧类型 | 载荷 | 说明 |
|---|---|---|
| `TEXT` (1) | len + UTF-8 文本 | 文本消息 |
| `FILE_OFFER` (2) | 文件名 + 大小 + SHA-256 | 发送方发起文件传输 |
| `FILE_CHUNK` (3) | 偏移 + 长度 + 数据 | 分块数据 |
| `FILE_DONE` (4) | — | 发送完成 |
| `RESUME` (5) | 续传偏移 | 接收方回报已接收长度 |

**文件流程**：
发送方 `FILE_OFFER` → 接收方检查 `<name>.part` 长度并回 `RESUME(offset)` →
发送方 `seek(offset)` 续发 `FILE_CHUNK` → `FILE_DONE` → 接收方校验 SHA-256 →
通过则把 `.part` 改名为正式文件（重名自动加 `(1)` 后缀）。

分块大小由 `TransferPlanner.chunkSize` 按文件大小自适应（8KB ~ 256KB），
平衡内存占用与系统调用开销。

## 6. 界面清单（5 个 Activity）

| # | 界面 | 说明 |
|---|------|------|
| 1 | 首页 `HomeActivity` | 设备列表（推荐排序）、连接状态、搜索、权限提示条、各入口 |
| 2 | 传输面板 `TransferActivity` | 发文本、发文件、进度条、实时日志 |
| 3 | 传输历史 `HistoryActivity` | 记录列表（加载 / 空 / 错误态） |
| 4 | 传输详情 `TransferDetailActivity` | 单条记录完整信息 + 重新校验 SHA-256 |
| 5 | 设置 `SettingsActivity` | 设备名、自动接收、演示模式、接收目录、清空历史 |

导航：首页 → 传输面板 / 历史 / 设置；历史列表 → 点击 → 详情。

## 7. 测试

| 测试类 | 覆盖点 |
|---|---|
| `P2pTransferTest` | 本机回环跑两个实例，验证文本与 256KB 文件往返、字节一致 |
| `TransferPlannerTest` | 分块上下界、续传偏移、进度、ETA、退避、格式化 |
| `PeerRankerTest` | 收藏优先、最近传输加权、失败记录不计分 |
| `HashUtilTest` | SHA-256 计算与匹配（含负字节十六进制正确性） |

## 8. 构建与运行

- JDK 17+（本机使用 Android Studio 自带 JBR 25，已在 `gradle.properties` 指定，禁止联网下载工具链）
- 编译：`./gradlew :app:assembleDebug`
- 单测：`./gradlew :app:testDebugUnitTest`

**单机体验**：设置页打开「演示模式」（或首页权限提示条里的「用演示模式」），
进入传输面板即可发消息 / 发文件，数据在本机回环收发。

**两台设备**：都安装后，首页「搜索设备」→ 点列表里的对端 → 对端确认「连接」→
状态变为「已连接（组主 / 组员）」后进入传输面板互发。
