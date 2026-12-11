# 镜头（Lens · 极简版）

手机端**无 root、无无障碍、无联网**的画面识别小窗。
只用两条系统能力：悬浮窗（画小窗）+ MediaProjection（采集画面）。

- 检测：纯 Kotlin 写的经典 CV（帧差 → 形态学 → 连通域 → 人形过滤 → IOU 跟踪），**没有模型、没有 OpenCV、没有 NDK**
- 采集：MediaProjection + ImageReader（半分辨率），10~15 fps
- 显示：`TYPE_APPLICATION_OVERLAY` 小窗，不穿透、可拖动、到点自动消失
- 不申请 `INTERNET`，不读别的进程，不申请任何 root 相关权限

> 已知限制：帧差只能抓"动"的目标；站着不动的敌人会漏。距离是按框高粗略反推的，不是真实距离。

---

## 〇、只想拿 APK、不想装开发工具：用 GitHub 云端编译（约 5 分钟）

仓库里已经放好 `.github/workflows/build-apk.yml`，推上去就会自动编出 APK。

```powershell
.\push-and-build.ps1 -RepoName lens-apk
```

- 装了 [GitHub CLI](https://cli.github.com)（`gh auth login`）→ 全自动建仓库 + 推送；
- 没装 → 脚本会打印"手动三步"（建仓库、git push、去 Actions 下 Artifacts）。

编译完在 **Actions → 最新运行 → 页面底部 Artifacts → `lens-debug-apk.zip`**，
解压得到 `app-debug.apk`，拷到手机安装（或 `adb install -r app-debug.apk`）。

> 打 tag 再推（`git tag v1 && git push --tags`）会把 APK 直接挂到 Release 里，方便长期下载。

---

## 一、怎么编（两条路，选一条）

### 路 A：Android Studio（推荐，最省事）

1. 装 [Android Studio](https://developer.android.com/studio)（自带 JDK 与 SDK）
2. `File → Open` 选本目录 → 等 Gradle 同步完成
3. `Build → Build App Bundle(s) / APK(s) → Build APK(s)`
4. 产物在 `app/build/outputs/apk/debug/app-debug.apk`

### 路 B：命令行

需要 JDK 17+ 和 Android SDK（platform 34、build-tools 34）。

```bat
:: 在 SDK Manager 里装好 platform-34 与 build-tools;34.0.0 后
echo sdk.dir=C:\\Users\\你的用户名\\AppData\\Local\\Android\\Sdk> local.properties
gradle :app:assembleDebug
```
没有 `gradle` 就先装 Gradle 8.7，或者直接用路 A（Android Studio 会自动生成 gradlew）。

### 装到手机

```bat
adb install -r app\build\outputs\apk\debug\app-debug.apk
```
没有 adb 就把 APK 拷到手机，用文件管理器点安装（要允许"未知来源"）。

---

## 二、怎么用

1. 打开"镜头" → **① 授予悬浮窗权限**（系统设置里打开"显示在其他应用上层"）
2. **② 开始屏幕采集** → 系统弹"开始录制或投放？" → 允许（状态栏会出现共享图标，这是系统行为）
3. **③ 显示小窗** → 切到游戏，右上角会出现小窗
4. 到点自动停（默认 90 秒）；也可以回 App 点"一键停"

小窗操作：拖动移动位置；短按切换"预览 / 条状"。

---

## 三、参数（App 里直接调）

| 参数 | 默认 | 说明 |
|---|---|---|
| 检测分辨率宽度 | 400 | 越小越快，识别越糊 |
| 灵敏度（帧差阈值） | 14 | 越小越灵敏，误检越多；满屏乱框就调到 20~25 |
| 采集帧率上限 | 12 | 调高更跟手，也更费电 |
| 小窗宽度 | 150dp | 小一点更不挡视野 |
| 自动停机 | 90s | 到点自动关采集+小窗；0 = 不停（不推荐） |

---

## 四、文件结构

```
phone-lite/
├─ settings.gradle.kts / build.gradle.kts / gradle.properties
├─ build.bat                     一键构建（检查 JDK/SDK）
├─ app/build.gradle.kts          无第三方依赖
└─ app/src/main/
   ├─ AndroidManifest.xml        只有悬浮窗 + MediaProjection，无无障碍
   └─ java/com/lens/lens/
      ├─ Core.kt                 参数 / Frame / Hub
      ├─ Detector.kt             ★ 纯 Kotlin 经典 CV（无 OpenCV）
      ├─ Tracker.kt              IOU 跟踪 + 距离估算
      ├─ OverlayView.kt          小窗绘制（预览 / 条状）
      ├─ OverlayService.kt       悬浮窗 + 拖动 + 自动停机
      ├─ ProjectionService.kt    MediaProjection → ImageReader → Detector
      └─ MainActivity.kt         三步引导 + 参数
```

---

## 五、常见问题

| 现象 | 原因 / 处理 |
|---|---|
| 点"显示小窗"没反应 | 没给悬浮窗权限 |
| 小窗一直"等待数据" | 没做第②步采集授权，或授权被取消 |
| 满屏乱框 | 灵敏度调到 20~25，或把检测宽度降到 320 |
| 该有的人不框 | 目标没在动（帧差抓不到）；或灵敏度降到 10 |
| 手机上装不上 | 允许"未知来源"；或 `adb install` 报错时先卸旧版 |
| 编译报 SDK 版本 | SDK Manager 里装 platform 34 与 build-tools 34.0.0 |

---

## 六、这套东西的边界

- 客户端侧**没有可被枚举的痕迹**（没有无障碍服务、没有虚拟显示器查询接口、不碰游戏进程），但 **MediaProjection 会在状态栏显示共享图标** —— 人能看到，游戏进程看不到。
- 检测能力有限（经典 CV），别指望它替代真人对枪。
- 不保证不被封：服务端行为统计是另一层，见 `../arena-breakout-esp/docs/14-服务端统计对抗.md`。
