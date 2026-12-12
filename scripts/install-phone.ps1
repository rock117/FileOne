#Requires -Version 5.1
<#
.SYNOPSIS
    把 FileOne 安装到已连接的 Android 手机。

.DESCRIPTION
    自动定位 adb、构建 debug APK、选择设备并安装。
    同时连接了模拟器和真机时优先选真机。

.PARAMETER Serial
    指定设备序列号（adb devices 里看到的那个），多设备时用它跳过选择。

.PARAMETER SkipBuild
    跳过构建，直接安装已有的 APK。

.PARAMETER UninstallFirst
    先卸载再安装。签名冲突或版本降级装不上时用。

.PARAMETER GrantPermissions
    安装后尝试授予通知权限与「所有文件访问」。

.PARAMETER NoLaunch
    安装后不自动打开应用。

.EXAMPLE
    .\install-phone.ps1
.EXAMPLE
    .\install-phone.ps1 -Serial 4A2F1B7C -GrantPermissions
.EXAMPLE
    .\install-phone.ps1 -SkipBuild -UninstallFirst
#>
param(
    [string]$Serial,
    [switch]$SkipBuild,
    [switch]$UninstallFirst,
    [switch]$GrantPermissions,
    [switch]$NoLaunch
)

$ErrorActionPreference = "Continue"
$packageName = "com.example.fileone"
$projectRoot = Split-Path -Parent $PSScriptRoot
$apkPath = Join-Path $projectRoot "app\build\outputs\apk\debug\app-debug.apk"

function Write-Step($text) { Write-Host "`n==> $text" -ForegroundColor Cyan }
function Write-Ok($text) { Write-Host "    $text" -ForegroundColor Green }
function Write-Warn($text) { Write-Host "    $text" -ForegroundColor Yellow }
function Fail($text) {
    Write-Host "`n[失败] $text" -ForegroundColor Red
    exit 1
}

# ---------- 1. 定位 adb ----------
Write-Step "查找 adb"
$adb = $null
$candidates = @()
if ($env:ANDROID_HOME) { $candidates += (Join-Path $env:ANDROID_HOME "platform-tools\adb.exe") }
if ($env:ANDROID_SDK_ROOT) { $candidates += (Join-Path $env:ANDROID_SDK_ROOT "platform-tools\adb.exe") }
$candidates += (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe")

foreach ($candidate in $candidates) {
    if (Test-Path $candidate) { $adb = $candidate; break }
}
if (-not $adb) {
    $onPath = Get-Command adb -ErrorAction SilentlyContinue
    if ($onPath) { $adb = $onPath.Source }
}
if (-not $adb) {
    Fail "找不到 adb。请安装 Android SDK Platform-Tools，或设置 ANDROID_HOME 环境变量。"
}
Write-Ok $adb

# ---------- 2. 构建 ----------
if ($SkipBuild) {
    Write-Step "跳过构建"
    if (-not (Test-Path $apkPath)) { Fail "没有找到 APK：$apkPath" }
} else {
    Write-Step "构建 debug APK"
    $gradlew = Join-Path $projectRoot "gradlew.bat"
    if (Test-Path $gradlew) {
        Push-Location $projectRoot
        try {
            & $gradlew assembleDebug --console=plain
            if ($LASTEXITCODE -ne 0) { Fail "Gradle 构建失败，详见上面的输出。" }
        } finally {
            Pop-Location
        }
    } else {
        $gradle = Get-Command gradle -ErrorAction SilentlyContinue
        if (-not $gradle) { Fail "找不到 gradlew.bat，也没有全局 gradle 可用。" }
        Push-Location $projectRoot
        try {
            & gradle assembleDebug --console=plain
            if ($LASTEXITCODE -ne 0) { Fail "Gradle 构建失败，详见上面的输出。" }
        } finally {
            Pop-Location
        }
    }
    if (-not (Test-Path $apkPath)) { Fail "构建完成但没有找到 APK：$apkPath" }
    Write-Ok ("APK: {0:N1} MB" -f ((Get-Item $apkPath).Length / 1MB))
}

# ---------- 3. 选择设备 ----------
Write-Step "查找已连接的设备"
& $adb start-server *> $null

$devices = @()
$unauthorized = @()
foreach ($line in (& $adb devices -l | Select-Object -Skip 1)) {
    if ($line -match '^(\S+)\s+(\S+)\s*(.*)$') {
        $devSerial = $Matches[1]
        $state = $Matches[2]
        $rest = $Matches[3]
        if ($state -eq "unauthorized") { $unauthorized += $devSerial; continue }
        if ($state -ne "device") { continue }

        $model = ""
        if ($rest -match 'model:(\S+)') { $model = $Matches[1] }
        $devices += [pscustomobject]@{
            Serial     = $devSerial
            Model      = $model
            IsEmulator = ($devSerial -like "emulator-*")
        }
    }
}

if ($unauthorized.Count -gt 0) {
    Write-Warn "有设备未授权：$($unauthorized -join ', ')"
    Write-Warn "请在手机上点「允许 USB 调试」，然后重跑本脚本。"
}

if ($devices.Count -eq 0) {
    Write-Host @"

没有检测到可用设备。请依次确认：
  1. 手机已用 USB 连接，且「开发者选项 → USB 调试」已打开
  2. 手机弹出的「允许 USB 调试」已点允许
  3. 数据线支持传输（部分线只能充电）
  4. 无线调试可先执行：adb connect 手机IP:5555
"@ -ForegroundColor Yellow
    exit 1
}

$target = $null
if ($Serial) {
    $target = $devices | Where-Object { $_.Serial -eq $Serial } | Select-Object -First 1
    if (-not $target) { Fail "设备 $Serial 不在已连接列表里。" }
} elseif ($devices.Count -eq 1) {
    $target = $devices[0]
} else {
    $physical = @($devices | Where-Object { -not $_.IsEmulator })
    if ($physical.Count -eq 1) {
        $target = $physical[0]
        Write-Warn "检测到多个设备，已优先选择真机：$($target.Serial)"
    } else {
        Write-Host "`n检测到多个设备，请选择要安装的目标：" -ForegroundColor Yellow
        for ($i = 0; $i -lt $devices.Count; $i++) {
            $kind = if ($devices[$i].IsEmulator) { "模拟器" } else { "真机" }
            Write-Host ("  [{0}] {1}  {2}  ({3})" -f $i, $devices[$i].Serial, $devices[$i].Model, $kind)
        }
        $choice = Read-Host "输入序号"
        if ($choice -notmatch '^\d+$' -or [int]$choice -ge $devices.Count) { Fail "序号无效。" }
        $target = $devices[[int]$choice]
    }
}
Write-Ok ("目标设备：{0} {1}" -f $target.Serial, $target.Model)

# ---------- 4. 安装 ----------
if ($UninstallFirst) {
    Write-Step "卸载旧版本"
    & $adb -s $target.Serial uninstall $packageName 2>&1 | Out-Null
    Write-Ok "已卸载（如果之前没装过会提示失败，可忽略）"
}

Write-Step "安装 APK"
Write-Warn "若手机弹出「安装确认」或安全检测页面，请在手机上点允许；脚本最多等待 3 分钟。"
$tmpOut = [System.IO.Path]::GetTempFileName()
$tmpErr = "$tmpOut.err"
$proc = Start-Process -FilePath $adb `
    -ArgumentList @("-s", $target.Serial, "install", "-r", "-d", $apkPath) `
    -NoNewWindow -PassThru `
    -RedirectStandardOutput $tmpOut -RedirectStandardError $tmpErr

if (-not $proc.WaitForExit(180000)) {
    try { $proc.Kill() } catch { }
    Remove-Item $tmpOut, $tmpErr -ErrorAction SilentlyContinue
    Write-Host @"

[超时] 安装超过 3 分钟仍未完成，通常是手机端在等待确认：
  · ColorOS / 部分国产系统：设置 → 开发者选项 → 打开「USB 安装」或「通过 USB 安装应用」
  · 安装时手机可能弹出安全检测页，需要点「继续安装」
  · 部分系统首次安装需登录账号或插入 SIM 卡

完成上述设置后重跑：.\install-phone.ps1 -SkipBuild
"@ -ForegroundColor Yellow
    exit 1
}

$installOutput = @()
if (Test-Path $tmpOut) { $installOutput += Get-Content $tmpOut }
if (Test-Path $tmpErr) { $installOutput += Get-Content $tmpErr }
Remove-Item $tmpOut, $tmpErr -ErrorAction SilentlyContinue
$installOutput | ForEach-Object { Write-Host "    $_" }

if ($installOutput -match "Success") {
    Write-Ok "安装成功"
} else {
    if ($installOutput -match "INSTALL_FAILED_UPDATE_INCOMPATIBLE|signatures do not match") {
        Fail "签名冲突：请加 -UninstallFirst 参数重跑（会清掉应用数据）。"
    }
    if ($installOutput -match "INSTALL_FAILED_VERSION_DOWNGRADE") {
        Fail "版本降级被拒：请加 -UninstallFirst 参数重跑。"
    }
    Fail "安装失败，详见上面的输出。"
}

# ---------- 5. 可选：授权 ----------
if ($GrantPermissions) {
    Write-Step "授予权限"
    & $adb -s $target.Serial shell pm grant $packageName android.permission.POST_NOTIFICATIONS 2>&1 | Out-Null
    & $adb -s $target.Serial shell appops set $packageName MANAGE_EXTERNAL_STORAGE allow 2>&1 | Out-Null
    Write-Ok "已尝试授予通知权限与「所有文件访问」（系统版本不支持时会静默跳过）"
}

# ---------- 6. 启动 ----------
if (-not $NoLaunch) {
    Write-Step "启动应用"
    & $adb -s $target.Serial shell am force-stop $packageName 2>&1 | Out-Null
    $launch = & $adb -s $target.Serial shell am start -n "$packageName/.MainActivity" 2>&1
    if ($launch -match "Error") {
        Write-Warn "启动失败：$launch"
        Write-Warn "应用已装好，可在桌面手动打开。"
    } else {
        Write-Ok "已启动"
    }
}

Write-Host "`n完成。" -ForegroundColor Green
