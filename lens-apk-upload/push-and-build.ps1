<#
.SYNOPSIS
    把工程推到 GitHub，让云端自动编译出 APK（本机不需要 JDK / Android SDK）
.DESCRIPTION
    需要：git + GitHub 账号；装了 gh（GitHub CLI）就能全自动，没装就按提示手动建仓库。
    编译完成后，APK 在 GitHub 仓库的 Actions → 最新一次运行 → Artifacts 里下载。
.EXAMPLE
    .\push-and-build.ps1 -RepoName lens-apk
    .\push-and-build.ps1 -RepoName lens-apk -Private
#>
param(
    [string]$Dir = $PSScriptRoot,
    [string]$RepoName = "lens-apk",
    [switch]$Private
)

$ErrorActionPreference = "Stop"
Set-Location $Dir

function Need($name, $hint) {
    if (-not (Get-Command $name -ErrorAction SilentlyContinue)) {
        Write-Host "[!] 没有 $name。$hint" -ForegroundColor Yellow
        return $false
    }
    return $true
}

$hasGit = Need "git" "装 Git：https://git-scm.com/download/win"
if (-not $hasGit) { exit 1 }

if (-not (Test-Path ".git")) {
    git init -b main | Out-Null
    Write-Host "[ok] git init" -ForegroundColor Green
}

# 先确保工作区干净可提交
if (-not (Test-Path ".gitignore")) {
    "build/`n.gradle/`nlocal.properties`n.idea/`n*.iml" | Set-Content .gitignore -Encoding UTF8
}

git add -A
$st = git status --porcelain
if ($st) {
    git -c user.name="lens" -c user.email="lens@local" commit -m "lens: initial" | Out-Null
    Write-Host "[ok] 已提交" -ForegroundColor Green
} else {
    Write-Host "[ok] 没有新改动需要提交" -ForegroundColor Green
}

$hasGh = Need "gh" "装 GitHub CLI 可全自动：winget install --id GitHub.cli"
if ($hasGh) {
    $auth = gh auth status 2>&1
    if ($LASTEXITCODE -ne 0) {
        Write-Host "[!] 还没登录 GitHub，先执行：gh auth login" -ForegroundColor Yellow
        exit 2
    }
    $vis = if ($Private) { "--private" } else { "--public" }
    gh repo create $RepoName $vis --source=. --remote=origin --push
    if ($LASTEXITCODE -eq 0) {
        $user = (gh api user --jq .login)
        Write-Host ""
        Write-Host "[完成] 云端正在编译，约 2~4 分钟。" -ForegroundColor Green
        Write-Host "  看进度：https://github.com/$user/$RepoName/actions"
        Write-Host "  下 APK：上面页面 → 最新运行 → Artifacts → lens-debug-apk.zip"
        exit 0
    }
    Write-Host "[!] gh repo create 失败，改用手动步骤" -ForegroundColor Yellow
}

Write-Host ""
Write-Host "手动三步（各 30 秒）：" -ForegroundColor Cyan
Write-Host "  1) 打开 https://github.com/new ，仓库名填 $RepoName ，不要勾 README"
Write-Host "  2) 本目录执行（把 你的用户名 换掉）："
Write-Host "       git remote add origin https://github.com/你的用户名/$RepoName.git"
Write-Host "       git push -u origin main"
Write-Host "  3) 打开 https://github.com/你的用户名/$RepoName/actions 等编译完，"
Write-Host "     在最新运行页底部 Artifacts 下载 lens-debug-apk.zip，解压就是 app-debug.apk"
Write-Host ""
Write-Host "装到手机：adb install -r app-debug.apk  （或拷到手机点安装）" -ForegroundColor Green
