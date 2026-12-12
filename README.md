# FileOne

一个为「日常顺手」而做的 Android 文件管理器。Kotlin + Jetpack Compose，遵循 Android 10+ Scoped Storage 模型。

> 状态：**开发中**。当前完成 23/65 项任务，已可运行：权限引导、目录浏览、文件操作、撤销到回收站。规格与任务见 [`openspec/changes/init-file-manager-app`](openspec/changes/init-file-manager-app)。

## 设计取向

首版不追求功能数量，而是四个可验证的标准：**少点击、找得到、可恢复、看得懂**。

- 分类聚合首页 + 最近文件，而不是一进来就面对目录树
- 每个目录独立记忆排序 / 视图 / 滚动位置
- 删除默认进回收站，误操作可挽回
- 视觉与交互由单一设计令牌驱动，主题可切换且无障碍达标

## 已实现

| 能力 | 说明 |
|---|---|
| 存储权限 | 媒体权限引导、可选「所有文件访问」、受限模式降级 |
| 存储卷 | 内部存储与 SD 卡枚举，含容量概要 |
| 统一文件访问 | `File` / `MediaStore` / SAF 三路实现 + 权限驱动路由 |
| 目录浏览 | 列表 / 网格、四种排序、面包屑、骨架屏、空态与错误态 |
| 目录级记忆 | 排序、视图、滚动位置按目录持久化（Room） |
| 快速定位 | 首字母索引条（>50 项时出现） |
| 缩略图 | 图片（Coil）、视频抽帧、APK 图标，滚动时暂停加载 |
| 文件操作 | 新建、重命名、复制、移动、删除、属性、分享 |
| 冲突处理 | 覆盖 / 保留两者 / 跳过 |
| 回收站 | 删除默认移入 `.fileone_trash`，可恢复、可清空、过期清理 |
| 批量操作 | 多选、底部操作栏、批量重命名（模板 + 预览） |
| 后台任务 | WorkManager 前台服务执行批量操作，进度与取消 |

## 规划中

分类聚合首页、文件搜索（含拼音首字母）、文件预览、撤销栈、存储分析（大文件 / 重复文件）、设置页、视觉与交互设计体系、目录收藏。

## 技术栈

- **语言 / UI**：Kotlin 2.0、Jetpack Compose（Material 3）、Navigation Compose
- **架构**：单模块 MVVM + Repository，Hilt 依赖注入
- **存储**：Room（目录偏好、回收站）、DataStore（SAF 授权）
- **异步**：Coroutines + WorkManager（`HiltWorkerFactory`）
- **图片**：Coil；视频缩略图用 `ThumbnailUtils` 抽帧
- **SDK**：minSdk 29 / targetSdk 35，compileSdk 35

## 架构要点

### 统一文件访问

UI 只依赖 `FileSource`，底层按权限与路径特征路由：

```
FULL（所有文件访问） → FileFileSource      java.io.File，性能最好
MEDIA（仅媒体权限）   → MediaStoreFileSource
受限目录（Android/data、Android/obb） → SafFileSource（需用户单独授权）
```

`FileSourceRouter` 决定用哪一路；受限目录未授权时抛出 `RESTRICTED_PATH`，由 UI 展示授权引导。

### 删除与回收站

删除项在同卷内 `rename` 进 `.fileone_trash`（O(1)，不占双倍空间），跨卷退化为 copy + delete。元数据落 Room，支持恢复、彻底删除与过期清理。回收站目录即使开启「显示隐藏文件」也不会出现在浏览列表。

## 目录结构

```
app/src/main/java/com/example/fileone/
├── data/
│   ├── db/          Room 数据库（dir_prefs、trash）+ 迁移
│   ├── ops/         文件操作（复制/移动/删除/冲突策略/名称校验）
│   ├── prefs/       目录级浏览偏好仓库（LRU + 持久化）
│   ├── storage/     权限探测、存储卷、三路 FileSource、SAF 授权
│   ├── trash/       回收站
│   └── worker/      批量操作的 Worker 与调度器
├── domain/
│   ├── model/       FileItem、SortOrder、名称校验、目标目录判定
│   └── repository/  StorageRepository
└── ui/
    ├── browser/     浏览页、ViewModel、缩略图、索引条、对话框、快捷面板
    ├── common/      格式化工具
    ├── ops/         分享
    ├── permission/  权限引导
    └── storage/     受限目录授权卡
```

## 构建

需要 JDK 17 与 Android SDK 35。

```bash
./gradlew assembleDebug
```

> 若 Gradle wrapper 下载发行包超时（首次构建常见），可改用本机 Gradle 8.9+：
>
> ```bash
> gradle assembleDebug
> ```

产物：`app/build/outputs/apk/debug/app-debug.apk`

## 测试

仓库包含两类测试：

**单元测试**（纯 JVM）：`./gradlew test`

**设备测试**（存储访问、文件操作语义，需连接设备或模拟器）：

```bash
./gradlew assembleDebug assembleDebugAndroidTest

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

# 部分用例需要「所有文件访问」权限
adb shell appops set com.example.fileone MANAGE_EXTERNAL_STORAGE allow

adb shell am instrument -w \
  -e class com.example.fileone.FileOperationTest \
  com.example.fileone.test/androidx.test.runner.AndroidJUnitRunner
```

## 规格驱动开发

本项目用 [OpenSpec](https://github.com/Fission-AI/OpenSpec) 管理变更：每个能力先写规格（行为契约），再写设计与任务，实现后逐项勾选。

```
openspec/changes/init-file-manager-app/
├── proposal.md     变更动机、能力清单、影响面
├── design.md       技术决策与风险
├── tasks.md        65 项任务与验收标准
└── specs/          11 个能力域的行为规格
```

```bash
openspec status --change init-file-manager-app    # 查看进度
openspec validate init-file-manager-app           # 校验规格
```

## 已知限制

- `Android/data` 与 `Android/obb` 在 Android 11+ 不出现在目录列表中，SAF 授权引导目前缺少入口（需从设置页进入）
- 批量操作的进度通知未做端到端点击验证（取消逻辑已实现）
- 压缩包、远程存储（SMB/FTP/网盘）、Root 能力不在当前范围

## 许可

尚未指定许可证。
