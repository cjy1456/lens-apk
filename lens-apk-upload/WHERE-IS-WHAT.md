# 东西都在哪（位置对照表）

工作目录：`C:\Users\15519\Documents\deepseek-harness\default-workspace`

## 1. 要装到手机上的东西

| 是什么 | 在哪 | 现在有吗 |
|---|---|---|
| **APK 安装包** | `<工作目录>\phone-lite\app\build\outputs\apk\debug\app-debug.apk` | ❌ **还没有**（本机没有 JDK/SDK，编不出来） |
| 云端编出来的 APK | GitHub 仓库 → Actions → 最新运行 → Artifacts → `lens-debug-apk.zip` | 推上去后 2~4 分钟就有 |
| 源码压缩包（可直接传给别的机器） | `<工作目录>\dist\phone-lite-src.zip`（23 KB） | ✅ 有 |

## 2. 工程与脚本

| 文件 | 路径 | 干什么 |
|---|---|---|
| 工程根目录 | `<工作目录>\phone-lite\` | 用 Android Studio 打开这个目录 |
| 一键安装到手机 | `phone-lite\install-to-phone.ps1` | 自动找 adb / 找 APK / 安装 / 启动 |
| 一键推 GitHub 云端编译 | `phone-lite\push-and-build.ps1` | 建仓库 + 推 + 触发 Actions |
| 本地构建（有 SDK 时） | `phone-lite\build.bat` | `assembleDebug` |
| 云端编译配置 | `phone-lite\.github\workflows\build-apk.yml` | 推上去自动跑 |
| 说明书 | `phone-lite\README.md` | 构建 / 使用 / 参数 / FAQ |

## 3. 源码（7 个 Kotlin 文件）

```
phone-lite\app\src\main\
├─ AndroidManifest.xml                   只有悬浮窗 + 采集，无无障碍
└─ java\com\lens\lens\
   ├─ Core.kt          参数 / Frame / Hub
   ├─ Detector.kt      ★ 纯 Kotlin 经典 CV（无 OpenCV、无 NDK）
   ├─ Tracker.kt       IOU 跟踪 + 距离估算
   ├─ OverlayView.kt   小窗绘制
   ├─ OverlayService.kt 悬浮窗 + 拖动 + 自动停机
   ├─ ProjectionService.kt MediaProjection → ImageReader → Detector
   └─ MainActivity.kt  三步引导 + 参数
```

## 4. 文档与工具（不是 APK 的一部分，供参考）

```
arena-breakout-esp\docs\   15 篇（架构 / 逆向 / ACE 对抗 / 封号 SOP / 运行模拟 …）
tools\ace_sim\             ace_sim.py（反作弊规则自查）
                           runtime_sim.py（离线跑一遍算法）
                           distribution.py（服务端分布自检）
                           noroot_run.py（暴露时间模拟）
container-esp\             容器同进程探针（本方案不用）
```

## 5. 拿到 APK 之后的两条安装路

**A. 用脚本（推荐）**
```powershell
cd C:\Users\15519\Documents\deepseek-harness\default-workspace\phone-lite
.\install-to-phone.ps1
```
脚本会自己找 adb（PATH → Android SDK → 模拟器自带）、找 APK（本目录 / dist / 下载 / 桌面），
列设备、装、启动。加上 `-GrantOverlay` 还能尝试免手动授予悬浮窗权限。

**B. 手动**
```powershell
adb install -r app-debug.apk
```
或把 APK 拷到手机，用文件管理器点安装（允许"未知来源"）。

## 6. 现在卡在哪（实测结论）

| 检查 | 结果 |
|---|---|
| `java` / `gradle` / `adb` / `git` | 全部不在 PATH |
| 全盘 `java.exe` | 没有 |
| Android SDK | 没有 |
| `dl.google.com` / `services.gradle.org` | 连接被重置（下不了工具链） |
| 系统里可见的 USB 设备/手机 | 0 个（手机没被这台机器识别） |

所以**这台机器既编不出 APK，也装不了**。三条落地路线按省事排序：

### 路线 1：Android Studio（最省事，自带 JDK + SDK + adb）
1. 装 [Android Studio](https://developer.android.com/studio)
2. `File → Open` → 选 `phone-lite` 目录 → 等同步
3. 手机用数据线连上（USB 调试打开）→ 点右上角 **▶ Run** → 直接装到手机并启动
   （Android Studio 自带 adb，不需要另外装）

### 路线 2：云端编，手机直接装（电脑上什么都不用装）
1. 把工程推到 GitHub（`push-and-build.ps1`，需要 git；或网页版拖拽上传）
2. Actions 跑完 → 手机浏览器登录 GitHub → 进仓库 **Releases**（打 tag 才有 .apk）或 **Actions → Artifacts**（zip）
3. 手机上解压/下载 .apk → 点安装（允许未知来源）

> 想直接在手机上点一下就装，用 **Release** 那条：`git tag v1 && git push --tags`，
> 构建会把 `app-debug.apk` 挂到 Release，手机浏览器点开就是安装包，不用解压。

### 路线 3：命令行（要先装 platform-tools）
```powershell
# 解压 platform-tools 到 C:\platform-tools\
cd phone-lite
.\install-to-phone.ps1          # 自动找 adb / 找 APK / 装 / 启动
```
