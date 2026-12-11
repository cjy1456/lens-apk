@echo off
rem ============================================================
rem  Lens (lite) - one-click build
rem  Needs: JDK 17+ and Android SDK (platform-34, build-tools 34.0.0)
rem ============================================================
setlocal

where java >nul 2>nul
if errorlevel 1 (
  echo [X] java not found. Install JDK 17+: https://adoptium.net
  exit /b 1
)

if not exist local.properties (
  if "%ANDROID_HOME%"=="" (
    echo [!] no local.properties and no ANDROID_HOME.
    echo     Install Android SDK, then create local.properties with one line:
    echo     sdk.dir=C\:\\Users\\YOURNAME\\AppData\\Local\\Android\\Sdk
    exit /b 1
  ) else (
    echo sdk.dir=%ANDROID_HOME:\=\\%> local.properties
  )
)

if exist gradlew.bat (
  call gradlew.bat :app:assembleDebug
) else (
  echo [!] no gradlew.bat, trying system gradle
  where gradle >nul 2>nul
  if errorlevel 1 (
    echo [X] no gradle. Two options:
    echo     1^) Open this folder in Android Studio, then Build ^> Build APK^(s^)
    echo     2^) Install Gradle 8.7 and run: gradle :app:assembleDebug
    exit /b 1
  )
  gradle :app:assembleDebug
)

echo.
echo Output: app\build\outputs\apk\debug\app-debug.apk
echo Install: adb install -r app\build\outputs\apk\debug\app-debug.apk
endlocal
