plugins {
    id("com.android.application")
}

android {
    namespace = "io.github.fishingboy.pta309player"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.fishingboy.pta309player"
        // 車機是 Android 4.2.2（API 17）
        minSdk = 17
        // 跟車機同一版，行為最單純；這個 app 只側載到這台車機，不上架
        targetSdk = 17
        versionCode = 7
        versionName = "0.7.0"
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    lint {
        // 只側載不上架，targetSdk 過舊的檢查不適用
        disable += setOf("ExpiredTargetSdkVersion", "OldTargetApi")
    }
}

// 刻意不加任何相依套件：新版 AndroidX 最低要 API 21 以上，這裡只用系統內建 API

// 建置完另外複製一份檔名帶版本號、不帶 debug 的 APK，放隨身碟時比較好認。
// 內容就是偵錯版：用偵錯金鑰簽章，側載到車機沒有差別，也不必另外管理正式的金鑰。
val namedApk = "pta-309-player-${android.defaultConfig.versionName}.apk"
val copyApk = tasks.register<Copy>("copyApk") {
    from(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk"))
    into(layout.buildDirectory.dir("dist"))
    rename { namedApk }
}
tasks.matching { it.name == "assembleDebug" }.configureEach { finalizedBy(copyApk) }
