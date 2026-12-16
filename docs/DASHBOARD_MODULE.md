# 伴生模块 P2 · 数据看板（增强版 3.1.0）

## 1. 模块定位

数据看板是增强版新增的**独立可运行伴生模块**。它不参与 Wi‑Fi Direct 组网和传输主流程，只做一件事：读取主 App 已经持久化的数据，生成统计视图并导出 CSV。

- **独立入口**：首页「看板」按钮 → `DashboardActivity`，可单独打开、单独演示，无需连接设备。
- **读主 App 数据**：直接读取 `AppContainer.transferStore`（`filesDir/transfers.json`）和 `AppContainer.chatStore`（`filesDir/chat_messages.json`）。
- **强制技术点**：
  - 图表绘制：自定义 `BarChartView`（Android Canvas 自绘柱状图 + 环形图），无第三方图表库依赖。
  - 文件导出：CSV 生成 + `FileProvider` 授权 + `ACTION_SEND` 系统分享选择器。

## 2. 功能

| 能力 | 实现 |
|---|---|
| 四项核心指标 | 传输总数、成功率、成功传输字节量、聊天消息数 |
| 明细统计 | 成功/失败/进行中、发送/接收、文本/文件、语音/群聊/私聊、涉及对端数 |
| 近 7 日趋势 | 按本地时区自然日聚合传输次数，Canvas 柱状图 |
| 状态分布 | 成功/失败/进行中占比，Canvas 环形图 |
| CSV 导出 | 传输记录与聊天记录分别导出，字段含逗号/引号时自动转义 |
| 系统分享 | 导出文件写入 `cacheDir/exports`，经 `FileProvider` 授予临时读权限后调起分享选择器 |

## 3. 关键设计

- **纯逻辑可测**：`DashboardStats`（统计聚合）与 `CsvExporter`（CSV 序列化）是纯 Kotlin 对象，不依赖 Android 框架，由 5 项 JVM 单测覆盖。
- **CSV 转义**：字段包含逗号、双引号、换行时用双引号包裹并把内部 `"` 翻倍，避免表格错列或注入。
- **分享安全**：文件放在应用私有缓存目录，通过 `FileProvider` 暴露 `content://` URI（`${applicationId}.fileprovider`），只授予 `FLAG_GRANT_READ_URI_PERMISSION`，不暴露 `file://` 路径。
- **主题一致**：沿用 v2.0.0 深色设计系统的颜色、圆角卡片与按钮样式。

## 4. 文件清单

| 文件 | 作用 |
|---|---|
| `ui/dashboard/DashboardStats.kt` | 传输/聊天统计聚合、近 7 日序列、状态分布 |
| `ui/dashboard/CsvExporter.kt` | CSV 生成与转义 |
| `ui/dashboard/BarChartView.kt` | 自绘柱状图 + 环形图 |
| `ui/dashboard/DashboardActivity.kt` | 看板界面、数据读取、导出与分享 |
| `res/layout/activity_dashboard.xml` | 看板布局 |
| `res/xml/file_paths.xml` | FileProvider 可共享目录配置 |
| `res/values/strings.xml` | 看板文案 |
| `AndroidManifest.xml` | Activity + FileProvider 声明 |
| `test/.../dashboard/DashboardDataTest.kt` | 5 项 JVM 单测 |

## 5. 演示步骤（真机）

1. 打开增强版 App，先用主功能传几条文本/文件、在群聊里发几条消息（产生数据）。
2. 首页点「看板」→ 观察四项指标、近 7 日柱状图、状态环形图与明细。
3. 点「传输记录」→ 系统分享选择器打开 → 选择「文件管理/网盘/微信」等，验证 CSV 可分享。
4. 点「聊天记录」同理验证。
