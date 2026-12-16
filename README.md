# pTp · 局域网 / P2P 文件互传 + 数据看板

本项目为多 module 的 Android 工程，包含两个可独立运行的 App：

| module | 定位 | 说明 |
| --- | --- | --- |
| `:app` | **基础版 · 文件互传** | Wi-Fi Direct 点对点传文本与文件，断点续传 + 加密，并通过 ContentProvider 暴露传输记录 |
| `:dashboard` | **增强版 · 数据看板** | 独立 App，通过 ContentResolver 读取基础版数据，生成统计报告 + Canvas 图表 + CSV 导出 |

## 基础版（:app）功能一览

- **设备发现与连接**：Wi-Fi Direct（`WifiP2pManager`）搜索、连接、组主/组员自动分工
- **文本消息**：输入即发，对端实时显示
- **文件传输**：系统文件选择器选文件（可多选），分块传输，进度/速度/剩余时间可见
- **断点续传**：接收方落 `.part` 文件，重连后按已有长度回传偏移，发送方 `seek` 继续
- **完整性校验**：发送前算 SHA-256，收完比对，详情页可再次校验
- **传输历史**：JSON 文件持久化，列表 → 详情，可清空，带传输统计汇总
- **推荐排序**：按收藏、最近传输、历史成功次数给设备打分排序
- **端到端加密**：EC-DH 密钥交换 + 配对码人工核对 + AES-CTR 流加密
- **分享直达**：从相册 / 文件管理器「分享到 pTp」直接发起传输
- **跨应用数据共享**：通过 `TransferDataProvider`（ContentProvider）导出传输记录

## 增强版（:dashboard）功能一览

- **跨应用读取数据**：通过 `ContentResolver` 访问基础版 `com.example.ptp.provider`
- **统计指标**：传输总数、成功率、总传输量、发送 / 接收占比
- **趋势图表**：Canvas 自绘柱状图（近 7 日传输趋势 · 状态分布）
- **CSV 导出**：传输记录导出 CSV 并分享

## 基础版界面（列表 → 详情）

| # | 界面 | 说明 |
|---|------|------|
| 1 | 首页 `HomeActivity` | 设备列表（推荐排序）、连接状态、搜索、断开、权限提示条、入口按钮 |
| 2 | 传输面板 `TransferActivity` | 发文本、发文件、剪贴板一键发送、进度/速度/剩余时间、实时日志 |
| 3 | 传输历史 `HistoryActivity` | 记录列表（加载/空/错误态）+ 传输统计汇总 |
| 4 | 传输详情 `TransferDetailActivity` | 单条记录完整信息 + 重新校验 + 断点续传偏移 |
| 5 | 设置 `SettingsActivity` | 设备名、自动接收、接收目录、清空历史 |

## 验收点对照

| 要求 | 实现 |
|---|---|
| ≥4 个界面，列表 → 详情 | 5 个 Activity，`HistoryActivity` → `TransferDetailActivity` |
| 数据持久化 | `TransferStore`（JSON 文件）+ `SettingsStore`（SharedPreferences） |
| 硬能力：后台任务 | `TransferService` 前台服务（`dataSync`），传输期间常驻并显示进度通知 |
| 协程 + ViewModel | 5 个 ViewModel（`viewModelScope` + `StateFlow`），IO/主线程分离 |
| 权限 + 降级 | `PermissionHelper`；拒绝「附近设备」时给出系统设置引导 |
| 自定义业务逻辑 | `TransferPlanner`（分块、续传偏移、ETA、退避）、`PeerRanker`、`HashUtil`、`Crypto` |
| 加载/空/错误态 | `StateOverlay` 统一组件 |
| 跨应用数据共享 | `TransferDataProvider`（ContentProvider）导出传输记录 JSON |

## 架构

```
pTp（根工程）
├── app/                    基础版：文件互传
│   └── com.example.ptp
│       ├── data/           TransferRecord / TransferStore / SettingsStore / TransferDataProvider
│       ├── domain/         TransferPlanner / PeerRanker / HashUtil / Crypto（纯 Kotlin，可单测）
│       ├── net/            TransferController + TransferService（前台服务）
│       ├── composition/    P2pTransfer（协议，断点续传 + 加密）
│       ├── helper/         P2pHelper（Wi-Fi Direct）、PermissionHelper
│       ├── object/         P2pReceiver、PeerStore
│       └── ui/             home / transfer / history / detail / settings / share / common
└── dashboard/              增强版：独立看板 App
    └── com.example.ptp.dashboard
        ├── data/           TransferRecord / DashboardStats / DashboardDataLoader
        └── ui/             DashboardActivity / BarChartView / CsvExporter
```

数据流（基础版）：`P2pReceiver` → `PeerStore`（StateFlow）→ `TransferController` → `P2pTransfer`；
UI 通过 ViewModel 订阅 `StateFlow`，传输结果写入 `TransferStore` 并驱动历史/详情。
看板 App 通过 `ContentResolver` 读取基础版 `TransferDataProvider` 暴露的传输记录。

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

- JDK 17+
- 基础版调试包：`./gradlew :app:assembleDebug`
- 看板调试包：`./gradlew :dashboard:assembleDebug`
- 单元测试：`./gradlew :app:testDebugUnitTest :dashboard:testDebugUnitTest`
- 静态检查：`./gradlew :app:lintDebug`
- 正式包：`./gradlew :app:assembleRelease`（默认未签名，产物在 `app/build/outputs/apk/release/`）

### 发布签名

正式上架需要使用你自己的密钥库，切勿提交私钥：

1. 将 `keystore.properties.example` 复制为 `keystore.properties`，填入密钥库路径与密码
2. 生成密钥库示例：
   `keytool -genkeypair -v -keystore release.jks -alias ptp-release -keyalg RSA -keysize 2048 -validity 10000`
3. `keystore.properties`、`*.jks`、`*.keystore` 已在 `.gitignore` 中忽略
4. 配置后再次执行 `./gradlew :app:assembleRelease` 即产出已签名 APK

## 测试

- `P2pTransferTest`：本机回环两个实例，文本与 256KB 文件往返、字节一致
- `P2pTransferSecureTest`：加密握手 + 配对码 + 加密通道往返
- `TransferPlannerTest`：分块上下界、续传偏移、ETA、退避、格式化
- `PeerRankerTest`：收藏优先、最近传输加权、失败记录不计分
- `CryptoTest`：密钥交换一致性、AES 加解密往返、配对码确定性
- `TransferStoreTest`：JSON 序列化/反序列化往返
- `DashboardDataTest`：看板统计聚合与 JSON 解析往返
