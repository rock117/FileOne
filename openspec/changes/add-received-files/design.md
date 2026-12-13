# Design

## Context

FileOne 已有 MediaStore 首页聚合与全盘搜索，但没有"按来源看最近收到的文件"的入口。微信/QQ 的真实接收目录位于 `Android/data/<包名>`，Android 11+ 禁止其他应用读取，即使持有「所有文件访问」也不例外。因此本能力只做公共可见区域的聚合与归因，不尝试绕过系统限制。

## Goals / Non-Goals

**Goals:**
- 一次查询拿到"最近收到的文件"，无需逐目录翻找
- 来源可辨认，时间顺序可信
- 搜索与类型过滤即时生效

**Non-Goals:**
- 不读取应用私有目录，不解析聊天数据库
- 不复制、不移动、不索引文件内容
- 不做后台常驻监听（进入页面时查询即可）

## Decisions

### 1. 数据来源：MediaStore.Downloads 为主，目录扫描为辅
- `MediaStore.Downloads`（API 29+）能覆盖浏览器、网盘、微信「保存到手机」等落到 Download 的文件，且带 `DATE_MODIFIED` 可直接倒序，无需遍历。
- 目录扫描仅覆盖固定白名单：`Download`、`Documents`、`tencent`、`QQfile_recv`、`Android/media/*`。白名单外不扫描，避免全盘遍历带来的耗时与耗电。
- 备选：全盘递归扫描 —— 慢且收益低，放弃。

### 2. 去重键：绝对路径
- MediaStore 记录与目录扫描结果可能指向同一文件，按 `absolutePath` 去重，保留先到的一条（MediaStore 优先，因其带 URI 便于缩略图）。

### 3. 来源推断：路径前缀 + 文件名特征
- `tencent/`、`Android/media/com.tencent.mm` → 微信；`com.tencent.mobileqq`、`QQfile_recv` → QQ；
- `Download/` 下文件名含 `baidunetdisk`、`quark`、`aliyundrive` 等特征 → 网盘；
- 其余 `Download/` → 浏览器；无法匹配 → 其他。
- 推断是启发式的，标注为「来源」而非「确定来源」，文案上不做绝对承诺。

### 4. 搜索与过滤在内存中完成
- 聚合结果通常只有数百条，加载一次后本地过滤即可，避免每次输入都重新查询。
- 复用 `PinyinIndex` 做中文匹配，规则与全局搜索一致。

### 5. 查询时机
- 进入页面时查询一次，并提供下拉/按钮刷新；不注册 ContentObserver，避免与首页的监听重复。

## Risks / Trade-offs

- [来源推断可能出错] → 文案只写「来源」，不写「由 XX 发送」，避免误导。
- [微信新版把文件放在私有目录] → 列表为空时给出明确说明与替代方案，而不是让用户以为功能坏了。
- [Android/media 目录因厂商定制差异不可读] → 单目录读取失败不影响其他来源，整体不报错。
