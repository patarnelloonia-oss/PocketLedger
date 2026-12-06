# 轻记账 (PocketLedger)

基于 **Kotlin + Jetpack Compose + Room + Material 3** 开发的原生 Android 记账软件（完整日常版）。

## 核心功能

- **快速记账与编辑**：底部弹出式记账面板，支持支出/收入切换、金额校验（精确到分，底层以 `Long` 分存储避免浮点误差）、日期选择、备注与 18 个预设收支分类。
- **收支明细与筛选**：按月份切换查看，顶部展示月支出、月收入、月结余与预算进度；支持按关键词（分类/备注）搜索、按全部/仅支出/仅收入筛选，按日分组展示流水。
- **可视化统计图表**：内置原生 Compose Canvas 环形分类占比图、当月每日收支趋势柱状图，以及带进度条的分类明细排行榜。
- **预算管理**：支持设置当月总预算与各支出分类预算，进度条按使用率自动区分正常（绿）、预警 ≥80%（琥珀）与超支（红）。
- **自定义分类与 CSV 导出**：支持新增/删除自定义分类（有账单关联的分类自动保护不可误删）；通过系统文件选择器（SAF）导出当月或全部账单为带 UTF-8 BOM 的 CSV 文件，Excel / WPS 打开中文不乱码，无需额外存储权限。
- **深色模式适配**：完整支持浅色 / 深色 Material 3 主题。

## 项目结构

```text
PocketLedger/
├── gradle/libs.versions.toml          # 依赖版本目录
├── app/build.gradle.kts               # App 模块配置（AGP 8.7.3 / Kotlin 2.0.21 / KSP）
└── app/src/main/java/com/example/pocketledger/
    ├── PocketLedgerApp.kt             # Application（初始化 Room 与 Repository）
    ├── MainActivity.kt                # Edge-to-Edge Compose 入口
    ├── data/
    │   ├── model/                     # Category, Transaction, Budget, TransactionWithCategory
    │   ├── local/                     # AppDatabase, DAOs, Converters
    │   └── repository/                # LedgerRepository（含预设分类与演示数据）
    ├── util/                          # FormatUtils, CsvExporter
    └── ui/
        ├── theme/                     # Material 3 色彩与排版
        ├── components/                # 图标徽章、月份切换器、Canvas 图表、记账弹窗
        ├── viewmodel/                 # LedgerViewModel
        ├── screens/                   # HomeScreen, StatsScreen, BudgetScreen, SettingsScreen
        └── PocketLedgerRoot.kt        # 底部导航与全局 Scaffold
```

## 运行与编译方式

1. 使用 **Android Studio**（建议 Ladybug 2024.2 及以上，内置 JDK 17）打开 `PocketLedger` 目录。
2. 等待 Gradle Sync 自动下载依赖并初始化 Gradle Wrapper。
3. 连接 Android 真机（Android 8.0 / API 26 及以上）或启动模拟器，点击 **Run** 即可运行。
4. 如需打包安装包，可在 Android Studio 菜单选择 **Build → Build Bundle(s) / APK(s) → Build APK(s)**。
5. 首次打开后，可在明细页空状态或「设置 → 生成当月演示账单」中一键填充测试数据体验图表与预算功能。
