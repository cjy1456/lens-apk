<#
.SYNOPSIS
    把 APK 直接装到连着电脑的手机上（自动找 adb、找 APK、装完自动打开）
.EXAMPLE
    .\install-to-phone.ps1
    .\install-to-phone.ps1 -Apk ..\dist\app-debug.apk
    .\install-to-phone.ps1 -GrantOverlay
#>
param(
    [string]$Apk = "",
    [switch]$GrantOverlay
)

$ErrorActionPreference = "Continue"
$pkg = "com.lens.lens"
$activity = "$pkg/.MainActivity"

function Say($t, $c = "Gray") { Write-Host $t -ForegroundColor $c }

# ───────── 1) 找 adb ─────────
function Find-Adb {
    $c = Get-Command adb -ErrorAction SilentlyContinue
    if ($c) { return $c.Source }

    $paths = @(
        "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe",
        "$env:ProgramFiles\Android\platform-tools\adb.exe",
        "C:\platform-tools\adb.exe",
        "C:\adb\adb.exe",
        "$env:USERPROFILE\platform-tools\adb.exe",
        "$env:USERPROFILE\Downloads\platform-tools\adb.exe",
        "C:\scrcpy\adb.exe"
    )
    foreach ($p in $paths) { if (Test-Path $p) { return $p } }

    # 模拟器常自带 adb
    foreach ($root in @("$env:ProgramFiles", "${env:ProgramFiles(x86)}", "$env:LOCALAPPDATA")) {
        if (-not (Test-Path $root)) { continue }
        $hit = Get-ChildItem $root -Filter adb.exe -Recurse -ErrorAction SilentlyContinue -Depth 5 |
               Select-Object -First 1
        if ($hit) { return $hit.FullName }
    }
    return $null
}

$adb = Find-Adb
if (-not $adb) {
    Say "没找到 adb。" "Yellow"
    Say "两条路，选一条：" "White"
    Say "  A) 装 platform-tools（10MB，解压即用）："
    Say "     https://dl.google.com/android/repository/platform-tools-latest-windows.zip"
    Say "     解压后把 platform-tools 目录里的 adb.exe 路径加进 PATH，或直接："
    Say "     .\install-to-phone.ps1 -Apk <你的apk>  （把 adb.exe 放到 C:\platform-tools\ 也行）"
    Say "  B) 如果装了 MuMu / 雷电 / 夜神 / scrcpy，本脚本会自动扫它们的 adb（现在没扫到）"
    exit 1
}
Say "adb: $adb" "DarkGray"

# ───────── 2) 找 APK ─────────
function Find-Apk {
    if ($Apk -and (Test-Path $Apk)) { return (Resolve-Path $Apk).Path }
    $dirs = @(
        $PSScriptRoot,
        (Join-Path $PSScriptRoot "app\build\outputs\apk\debug"),
        (Join-Path $PSScriptRoot "app\build\outputs\apk\release"),
        (Join-Path (Split-Path $PSScriptRoot -Parent) "dist"),
        "$env:USERPROFILE\Downloads",
        "$env:USERPROFILE\Desktop"
    )
    foreach ($d in $dirs) {
        if (-not (Test-Path $d)) { continue }
        $f = Get-ChildItem $d -Filter *.apk -Recurse -ErrorAction SilentlyContinue |
             Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if ($f) { return $f.FullName }
    }
    return $null
}

$apkPath = Find-Apk
if (-not $apkPath) {
    Say "没找到 APK 文件。" "Yellow"
    Say "先把它编出来（任选一条）："
    Say "  1) Android Studio 打开工程 → Build → Build APK(s)"
    Say "  2) 云端：.\push-and-build.ps1 -RepoName lens-apk  → Actions 里下 Artifacts"
    Say "编好后把 app-debug.apk 放到本目录，或：.\install-to-phone.ps1 -Apk D:\path\app-debug.apk"
    exit 2
}
Say "APK: $apkPath" "DarkGray"

# ───────── 3) 看设备 ─────────
$list = & $adb devices -l 2>&1
Say ""
Say "设备列表：" "White"
$list | ForEach-Object { Say "  $_" }

$ready = $list | Where-Object { $_ -match '^\S+\s+device\b' }
$unauth = $list | Where-Object { $_ -match '^\S+\s+unauthorized' }

if (-not $ready) {
    if ($unauth) {
        Say ""
        Say "手机已连上但未授权：解锁手机 → 弹窗点「允许 USB 调试」→ 再跑一次本脚本。" "Yellow"
    } else {
        Say ""
        Say "没发现已授权的设备。检查三件事：" "Yellow"
        Say "  1) 数据线插在「USB 调试」而不是「仅充电」（下拉通知栏选「文件传输/MTP」）"
        Say "  2) 开发者选项 → USB 调试 已打开"
        Say "  3) 换一根能传数据的线 / 换 USB 口（有些线只能充电）"
        Say ""
        Say "如果设备名显示成一串问号：装手机厂商的 USB 驱动，或直接用「无线调试」："
        Say "  手机：开发者选项 → 无线调试 → 配对（需要 adb pair 与 adb connect，可再问我）"
    }
    exit 3
}

# ───────── 4) 安装 ─────────
Say ""
Say "开始安装…" "White"
$installOut = & $adb install -r -d -g "$apkPath" 2>&1
$installOut | ForEach-Object { Say "  $_" }
if ($LASTEXITCODE -ne 0 -or ($installOut -join "`n") -match 'Failure') {
    Say "带 -g 安装失败，退回普通安装重试…" "Yellow"
    $installOut = & $adb install -r -d "$apkPath" 2>&1
    $installOut | ForEach-Object { Say "  $_" }
    if ($LASTEXITCODE -ne 0) {
        Say "安装失败。常见原因：" "Red"
        Say "  · 签名冲突：先卸载旧版  adb uninstall $pkg"
        Say "  · 空间不足 / 系统限制安装未知来源"
        exit 4
    }
}
Say "安装完成。" "Green"

# ───────── 5) 授悬浮窗权限（可选，很多机型免 root 可用） ─────────
if ($GrantOverlay) {
    & $adb shell appops set $pkg SYSTEM_ALERT_WINDOW allow 2>&1 | ForEach-Object { Say "  $_" }
    Say "已尝试免手动授予悬浮窗权限（若无效，去系统设置里手动开）。" "DarkGray"
}

# ───────── 6) 启动 ─────────
Say "启动应用…" "White"
& $adb shell am start -n $activity 2>&1 | ForEach-Object { Say "  $_" }
if ($LASTEXITCODE -ne 0) {
    & $adb shell monkey -p $pkg -c android.intent.category.LAUNCHER 1 2>&1 | Select-Object -Last 3 |
        ForEach-Object { Say "  $_" }
}

Say ""
Say "完成。手机上现在应该有「镜头」这个应用。" "Green"
Say "接下来在手机上：① 授予悬浮窗权限  ② 开始屏幕采集（系统弹窗允许）  ③ 显示小窗"
