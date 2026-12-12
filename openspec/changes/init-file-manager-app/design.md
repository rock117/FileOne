# Design

## Context

全新项目，无任何既有代码。约束：minSdk 29 / targetSdk 35（以最新稳定版为准）；Android 10+ Scoped Storage 模型；无 Root/Shizuku；需求见 proposal.md，行为契约见 `specs/`。

产品定位是"日常顺手"，因此设计取舍优先考虑高频路径的点击成本、误操作的可恢复性，以及视觉与手感的一致性，而非功能覆盖面。

## Goals / Non-Goals

**Goals:**
- 建立可演进的单一模块架构，文件操作正确性与进度反馈可靠。
- 在 Scoped Storage 约束下最大化可用能力（MediaStore + SAF + 可选 MANAGE_EXTERNAL_STORAGE）。
- 首页直达高频内容，浏览与操作路径的点击次数可控（打开分类 ≤1 次点击，指定目标目录 ≤2 次）。
- 视觉与交互由单一设计令牌驱动，主题可切换且无障碍达标。

**Non-Goals:**
- 不实现压缩包、远程存储（SMB/FTP/网盘）、Root 能力、文件加密保险箱——留待后续变更。
- 不做平板/折叠屏的多窗口专项优化（但 Compose 布局应天然自适应）。
- 不内置音视频播放器与 PDF 阅读器（系统分发）。
- 不做广告位、清理推荐弹窗、红点诱导等运营型设计。

## Decisions

### 1. 语言与 UI：Kotlin + Jetpack Compose (Material 3)
- 选择理由：官方主推、状态驱动 UI 适合文件列表的动态变化（进度、多选、排序切换）。
- 备选：传统 XML View —— 新项目无历史包袱，不予采用。
- 导航：`androidx.navigation:navigation-compose`；类型安全路由（Kotlin Serialization 参数）。

### 2. 架构：单模块 MVVM + Repository
- `app/` 单模块，包结构按层划分：`ui/`（Compose 屏幕 + ViewModel）、`data/`（Repository、数据源）、`domain/`（用例/模型）。
- ViewModel + `StateFlow` 暴露不可变 UI State；文件操作走 Repository → 数据源。
- 备选：多模块 —— MVP 阶段过度设计，后续需要再拆分。

### 3. 文件访问层：统一抽象 `FileSource`
- 定义统一文件项抽象（名称、大小、mtime、isDir、缩略图 URI），底层三路实现：
  - `java.io.File` 直读：已获 MANAGE_EXTERNAL_STORAGE 或对公共目录可用时（性能最好，支持递归遍历）。
  - `MediaStore`：媒体文件与公共目录枚举、缩略图（API 29 `loadThumbnail`）。
  - `DocumentFile`/SAF：用户授权的受限目录（如 `Android/data`）。
- 选择理由：单一抽象让 UI 层不感知访问方式；权限状态决定路由策略。
- 备选：只用 SAF —— 逐目录授权、遍历性能差，体验不可接受；只用 `java.io.File` —— 未获全部文件权限时公共目录写入受限。

### 4. 耗时操作：WorkManager + 通知进度
- 复制/移动/删除/分析放入 `CoroutineWorker`（或前台 Service + Worker），进度通过 `DataStore`/DB + 通知双重呈现；取消走 WorkManager 取消机制。
- 备选：纯协程在 ViewModel 中执行 —— 进程死亡即丢失，文件操作必须可存活。
- 冲突语义：粘贴时检测同名项，弹窗选择覆盖/自动改名/跳过（对应 file-operations 规格）。
- 批量重命名在 Worker 中串行执行（先整体校验，再逐项 rename），避免半成功。

### 5. 持久化
- `DataStore (Preferences)`：主题模式、动态取色开关、强调色、默认排序/视图、显示隐藏文件、回收站保留期。
- `Room`：
  - `favorites`（目标路径/URI、别名、排序序号）—— 目录收藏。
  - `trash`（原路径、回收站内路径、名称、大小、删除时间、MIME、来源卷）—— 回收站元数据。
  - `search_history`（关键字、时间）—— 搜索历史，保留 10 条。
  - `dir_prefs`（目录路径、排序方式/方向、视图模式、滚动位置）—— 目录级浏览偏好；配合内存 LRU 减少查询。
  - `open_with`（MIME、包名、组件）—— 打开方式记忆。
  - `analysis_*`（分类统计、大文件、重复组）—— 存储分析缓存，SHA-256 采样 + 全量两阶段控制成本。
- 文件项不建库——目录列表始终实时读取，避免缓存一致性问题。

### 6. 缩略图与图片：Coil
- Coil + 自定义 `Fetcher`/`Keyer` 对接 `MediaStore.loadThumbnail` 与视频帧提取；图片查看器滑动切换复用同目录列表数据源。
- 列表使用 `LazyColumn`/`LazyVerticalGrid`；滚动中暂停缩略图请求，滚动停止后恢复（Coil 的 `requestManager` 按滚动状态门控）。

### 7. 存储分析执行策略
- 单次遍历目录树累积分类统计，大文件用 Top-N 堆维护；重复文件先按大小分组（>1MB 起），组内再算哈希，避免全量哈希开销。
- 遍历走 `java.io.File`（有全量权限时）或 MediaStore + SAF 组合（受限模式），结果写入 Room。

### 8. DI：Hilt
- Hilt（Dagger）做依赖注入，与 Compose Navigation 集成成熟。
- 备选：手动 DI/Koin —— Hilt 更标准化，团队熟悉成本低。

### 9. 权限策略
- 申请 `READ_EXTERNAL_STORAGE`（SDK 29）/`READ_MEDIA_*`（SDK 33+）为基础权限；`MANAGE_EXTERNAL_STORAGE` 作为可选增强，在设置与受限提示中引导，绝不在首次启动强制弹窗。
- 受限（仅媒体权限）模式下：浏览退化为 MediaStore 分类视图，目录浏览提示引导授权；首页分类入口保留媒体类、其余显示授权引导。

### 10. 视觉与交互体系：设计令牌 + Material 3 动态主题
- 单一主题入口 `FileOneTheme`：由 `ThemeMode`（跟随系统/浅色/深色/纯黑）× `ColorSource`（动态取色 / 内置强调色）解析出 `ColorScheme`，再经 `CompositionLocal` 提供间距、圆角、字号、动效时长等令牌。
- 动态取色：API 31+ 使用 `dynamicLightColorScheme`/`dynamicDarkColorScheme`，低版本回退静态配色；纯黑模式在深色方案基础上把 surface/background 置为 `#000000` 并重新校准对比度。
- 字号层级用 Material 3 `Typography`，间距用 4dp 栅格，圆角分 8/12/16/24 四档，动效时长常量 200/250/300ms 与 `FastOutSlowInEasing`。
- 组件统一：文件项（列表/网格）、顶部栏 + 面包屑、底部操作栏、FAB、底部导航、对话框、Snackbar、空态、骨架屏各一份实现，跨页面复用，禁止页面内私有变体。
- 无障碍：触摸目标 ≥48dp、正文对比度 ≥4.5:1、图标按钮全部带 `contentDescription`、字号放大 200% 时允许换行/省略而不重叠。
- 基准参考：Files by Google（信息架构）、Solid Explorer（卡片与深色层次）、Material Files（M3 与动态取色实践）、主流系统文件管理器（分类首页心智）；不采用密集工具栏与技术向默认布局。
- 备选：自定义设计系统 —— 维护成本高且无障碍需自行兜底，M3 已覆盖所需语义。

### 11. 撤销与回收站实现
- 撤销栈：内存中保存最近一次可逆操作记录（类型、源/目标、时间戳），以底部 Snackbar 承载（≥5s）。仅对 rename/move/delete-to-trash/copy 提供撤销；撤销失败时提示原因并保持当前状态，不做部分回滚。
- 回收站位置：优先在**同一存储卷**内的隐藏目录 `.fileone_trash/` 下按 `<时间戳>_<原名>` 存放，保证 move 为同卷 rename（O(1)、不占双倍空间）；跨卷时退化为 copy + delete。
- 媒体文件删除：API 30+ 且目标在 MediaStore 中时，优先调用 `MediaStore.createTrashRequest` 交由系统回收站（系统 30 天自动清理），用户确认后执行；其余类型与低版本走应用回收站。两条路径对 UI 暴露同一 `TrashRepository` 接口。
- 一致性：回收站读取时以文件系统为准清理孤儿元数据；恢复时校验原路径可写，否则要求用户选择新位置。
- 清理：`PeriodicWorkRequest`（每日）按保留期删除过期项；不做基于容量的静默删除，仅提示。

### 12. 拼音与首字母匹配
- 引入 TinyPinyin（体积小、无网络依赖）做汉字→拼音转换，搜索时对候选文件名惰性计算全拼与首字母，结果缓存于 LRU（key 为文件名 + mtime）。
- 匹配优先级：原名包含匹配 → 全拼包含 → 首字母包含；三路结果按优先级去重合并，同一项只出现一次。
- 索引不落库、不预扫描：只在搜索遍历时对命中目录内的文件名即时转换，避免为大目录树建索引带来的启动与存储开销。

### 13. 首页数据聚合与缓存
- 首页各区块独立数据源与独立加载状态（互不阻塞）：存储用量（`StatFs` + `StorageStatsManager` 摘要）、收藏夹（Room）、最近文件（按卷扫描最近 mtime 或 MediaStore `DATE_MODIFIED` 倒序）、分类计数（MediaStore 分组查询）。
- 缓存策略：内存缓存 + `ContentObserver` 监听 MediaStore 变更，回到前台时增量刷新（比对 mtime 水位），避免每次进首页全盘扫描。
- 受限模式：文档/安装包分类不查询 MediaStore，直接返回"需授权"状态；不发起会失败的查询。

## Risks / Trade-offs

- [Play 商店对 MANAGE_EXTERNAL_STORAGE 审核严格] → 定位为可选能力；上架时在 Play Console 申报文件管理器用途；媒体权限路径保证基本可用。
- [`java.io.File` 在无全量权限时行为不一致（能读不能写）] → 访问层统一做写前探测（probe write），失败时提示并降级 SAF。
- [递归遍历大目录树卡顿/ANR] → 遍历全部放 IO dispatcher + 分批分页提交 UI；分析进度可取消。
- [SAF DocumentFile 遍历极慢] → 仅用于受限目录，结果按需懒加载，不递归预取。
- [重复文件哈希全量计算昂贵] → 大小预分组 + 分块读取；限定最小文件大小阈值。
- [回收站占用磁盘空间，用户无感] → 默认 30 天保留 + 设置中显示占用并提供清空；超过阈值仅提示不静默删除。
- [`MediaStore.createTrashRequest` 需要用户逐次确认，且仅 API 30+] → 媒体删除失败或低版本时自动回退应用回收站，两条路径行为对齐（都可恢复）。
- [跨卷移动进回收站退化为 copy+delete，大文件耗时长] → 走 Worker + 进度；提示用户跨卷操作较慢。
- [拼音转换对超长文件名或海量结果产生 CPU 开销] → LRU 缓存 + 仅在搜索路径启用 + 结果上限截断。
- [首页聚合频繁查询 MediaStore 导致耗电] → ContentObserver + mtime 水位增量刷新，禁止轮询。
- [动态取色在低版本不可用造成主题不一致] → 隐藏开关而非置灰；纯黑与静态配色均需通过对比度校验。
- [设计令牌约束需要团队纪律] → 令牌集中定义 + code review 检查硬编码颜色/尺寸；关键组件只暴露语义参数。

## Open Questions

- 应用包名与最终应用名（暂以 `com.example.fileone` 占位，上架前确定）。
- 目标设备是否含 TV/车机等特殊形态——默认按手机/平板处理。
- 回收站目录 `.fileone_trash` 的命名与是否纳入存储分析统计（当前：纳入磁盘占用，但排除在"大文件"推荐之外）。
