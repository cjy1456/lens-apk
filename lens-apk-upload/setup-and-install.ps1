<#
.SYNOPSIS
    One-shot: download the missing toolchain, build the APK, install it on the connected phone.

.DESCRIPTION
    This machine has no JDK / Android SDK / Gradle / adb, so the script downloads
    them into %LOCALAPPDATA%\lens-toolchain (~600 MB total, needs internet once),
    builds app-debug.apk, then installs it with adb and launches the app.

    Re-run safe: every step checks whether it is already done.

.EXAMPLE
    .\setup-and-install.ps1
    .\setup-and-install.ps1 -SkipBuild        # only install an existing APK
    .\setup-and-install.ps1 -Toolchain D:\tc  # custom toolchain folder
#>
param(
    [string]$Toolchain = "$env:LOCALAPPDATA\lens-toolchain",
    [switch]$SkipBuild,
    [switch]$GrantOverlay
)

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
$ProjectDir = $PSScriptRoot
$Pkg = "com.lens.lens"

function Step($t) { Write-Host ""; Write-Host "== $t ==" -ForegroundColor Cyan }
function Ok($t)   { Write-Host "   [ok] $t" -ForegroundColor Green }
function Warn($t) { Write-Host "   [!] $t" -ForegroundColor Yellow }
function Die($t)  { Write-Host "   [x] $t" -ForegroundColor Red; exit 1 }

function Download($url, $dest) {
    if (Test-Path $dest) { Ok "cached: $(Split-Path $dest -Leaf)"; return }
    Write-Host "   downloading $(Split-Path $dest -Leaf) ..."
    $tmp = "$dest.part"
    try {
        Invoke-WebRequest -Uri $url -OutFile $tmp -UseBasicParsing -TimeoutSec 1800
        Move-Item $tmp $dest -Force
        Ok "downloaded $(Split-Path $dest -Leaf) ($([math]::Round((Get-Item $dest).Length/1MB,1)) MB)"
    } catch {
        Remove-Item $tmp -ErrorAction SilentlyContinue
        Die "download failed: $url`n   ($($_.Exception.Message))`n   check internet / proxy, then re-run"
    }
}

function Unzip($zip, $dir) {
    if (Test-Path $dir) { return }
    Write-Host "   extracting $(Split-Path $zip -Leaf) ..."
    Expand-Archive -Path $zip -DestinationPath $dir -Force
}

# 工具链目录：优先 LOCALAPPDATA，不可写就退到工程目录下 .toolchain
try {
    New-Item -ItemType Directory -Force -Path $Toolchain -ErrorAction Stop | Out-Null
    $probe = Join-Path $Toolchain ".w"
    Set-Content $probe "x" -ErrorAction Stop
    Remove-Item $probe -Force
} catch {
    $Toolchain = Join-Path $ProjectDir ".toolchain"
    New-Item -ItemType Directory -Force -Path $Toolchain | Out-Null
}
Write-Host "toolchain: $Toolchain"

# ---------------------------------------------------------------- 1) adb
Step "1/6 adb (platform-tools)"
$ptDir = Join-Path $Toolchain "platform-tools"
$adb = Join-Path $ptDir "adb.exe"
if (-not (Test-Path $adb)) {
    $zip = Join-Path $Toolchain "platform-tools.zip"
    Download "https://dl.google.com/android/repository/platform-tools-latest-windows.zip" $zip
    Unzip $zip $Toolchain
}
if (-not (Test-Path $adb)) { Die "adb.exe not found after extract" }
Ok "adb: $adb"

# ---------------------------------------------------------------- 2) JDK
Step "2/6 JDK 17"
$jdkHome = $null
foreach ($d in @("$Toolchain\jdk", "$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Java")) {
    if (Test-Path $d) {
        $hit = Get-ChildItem $d -Filter java.exe -Recurse -ErrorAction SilentlyContinue |
               Where-Object { $_.FullName -match '\\bin\\java\.exe$' } | Select-Object -First 1
        if ($hit) { $jdkHome = Split-Path (Split-Path $hit.FullName -Parent) -Parent; break }
    }
}
if (-not $jdkHome) {
    $zip = Join-Path $Toolchain "jdk17.zip"
    Download "https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse" $zip
    $jdkDir = Join-Path $Toolchain "jdk"
    Unzip $zip $jdkDir
    $hit = Get-ChildItem $jdkDir -Filter java.exe -Recurse | Where-Object { $_.FullName -match '\\bin\\java\.exe$' } | Select-Object -First 1
    if (-not $hit) { Die "java.exe not found after extract" }
    $jdkHome = Split-Path (Split-Path $hit.FullName -Parent) -Parent
}
Ok "JAVA_HOME: $jdkHome"
$env:JAVA_HOME = $jdkHome
$env:PATH = "$jdkHome\bin;$env:PATH"

# ---------------------------------------------------------------- 3) cmdline-tools
Step "3/6 Android cmdline-tools"
$cmdDir = Join-Path $Toolchain "cmdline-tools"
$sdkManager = Join-Path $cmdDir "latest\bin\sdkmanager.bat"
if (-not (Test-Path $sdkManager)) {
    $zip = Join-Path $Toolchain "cmdline-tools.zip"
    Download "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip" $zip
    Unzip $zip $Toolchain
    $inner = Join-Path $cmdDir "bin"
    if (Test-Path $inner) {
        $latest = Join-Path $cmdDir "latest"
        if (-not (Test-Path $latest)) { New-Item -ItemType Directory -Force -Path $latest | Out-Null }
        Get-ChildItem $cmdDir | Where-Object { $_.Name -ne 'latest' } | ForEach-Object {
            Move-Item $_.FullName (Join-Path $latest $_.Name) -Force
        }
    }
}
if (-not (Test-Path $sdkManager)) { Die "sdkmanager.bat not found" }
Ok "sdkmanager: $sdkManager"

# ---------------------------------------------------------------- 4) SDK packages
Step "4/6 Android SDK packages (platform-34, build-tools 34)"
$sdkRoot = Join-Path $Toolchain "sdk"
New-Item -ItemType Directory -Force -Path $sdkRoot | Out-Null
$env:ANDROID_HOME = $sdkRoot
$env:ANDROID_SDK_ROOT = $sdkRoot

$platform = Join-Path $sdkRoot "platforms\android-34\android.jar"
if (-not (Test-Path $platform)) {
    Write-Host "   accepting licenses ..."
    $yes = ("y`n" * 40)
    $yes | & $sdkManager --sdk_root=$sdkRoot --licenses 2>&1 | Select-Object -Last 3 | ForEach-Object { Write-Host "     $_" }
    Write-Host "   installing packages (this takes a few minutes) ..."
    & $sdkManager --sdk_root=$sdkRoot "platform-tools" "platforms;android-34" "build-tools;34.0.0" 2>&1 |
        Select-Object -Last 5 | ForEach-Object { Write-Host "     $_" }
}
if (-not (Test-Path $platform)) { Die "android-34 platform not installed" }
Ok "SDK ready: $sdkRoot"

# ---------------------------------------------------------------- 5) build
Step "5/6 build APK"
$apk = Join-Path $ProjectDir "app\build\outputs\apk\debug\app-debug.apk"
if ($SkipBuild -and (Test-Path $apk)) {
    Ok "skip build, using existing APK"
} else {
    "sdk.dir=$($sdkRoot -replace '\\','\\')" | Set-Content (Join-Path $ProjectDir "local.properties") -Encoding ASCII

    $gradle = Join-Path $Toolchain "gradle\gradle-8.7\bin\gradle.bat"
    if (-not (Test-Path $gradle)) {
        $zip = Join-Path $Toolchain "gradle-8.7-bin.zip"
        Download "https://services.gradle.org/distributions/gradle-8.7-bin.zip" $zip
        Unzip $zip (Join-Path $Toolchain "gradle")
    }
    if (-not (Test-Path $gradle)) { Die "gradle.bat not found" }

    Push-Location $ProjectDir
    try {
        & $gradle :app:assembleDebug --no-daemon --stacktrace 2>&1 |
            Tee-Object -FilePath (Join-Path $Toolchain "build.log") |
            Select-Object -Last 25 | ForEach-Object { Write-Host "   $_" }
    } finally { Pop-Location }
    if (-not (Test-Path $apk)) {
        Die "build failed. Full log: $Toolchain\build.log`n   paste the last 30 lines here and I will fix it."
    }
}
Ok "APK: $apk"

# ---------------------------------------------------------------- 6) install
Step "6/6 install to phone"
$list = & $adb devices -l 2>&1
$list | ForEach-Object { Write-Host "   $_" }
$ready = $list | Where-Object { $_ -match '^\S+\s+device\b' }
if (-not $ready) {
    Warn "no authorized device found."
    Write-Host "   - unlock the phone, choose 'File transfer (MTP)' on the USB notification"
    Write-Host "   - Developer options -> USB debugging ON"
    Write-Host "   - tap 'Allow USB debugging' on the phone, then re-run this script"
    Write-Host "   APK is ready at: $apk"
    exit 3
}
& $adb install -r -d -g "$apk" 2>&1 | ForEach-Object { Write-Host "   $_" }
if ($LASTEXITCODE -ne 0) {
    Warn "retry without -g (some ROMs reject it)"
    & $adb install -r -d "$apk" 2>&1 | ForEach-Object { Write-Host "   $_" }
}
if ($GrantOverlay) {
    & $adb shell appops set $Pkg SYSTEM_ALERT_WINDOW allow 2>&1 | ForEach-Object { Write-Host "   $_" }
}
& $adb shell am start -n "$Pkg/.MainActivity" 2>&1 | ForEach-Object { Write-Host "   $_" }

Write-Host ""
Ok "installed and launched. On the phone: grant overlay -> start capture -> show window."
