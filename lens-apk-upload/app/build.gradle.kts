plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// 极简版：只有 Android SDK 就能编，不需要 NDK、不需要 OpenCV、没有第三方库。
android {
    namespace = "com.lens.lens"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.lens.lens"
        minSdk = 30          // MediaProjection + 前台服务类型需要 30+
        targetSdk = 34
        versionCode = 1
        versionName = "1.0-lite"
    }

    buildTypes {
        debug { isMinifyEnabled = false }
        release {
            isMinifyEnabled = false        // 不混淆，先保证能跑；稳定后再开
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // 只用系统 API + kotlin 标准库，无 androidx 依赖（MainActivity 直接继承 Activity）
}
