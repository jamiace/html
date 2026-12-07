plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 模型與 sherpa-onnx 函式庫由 scripts/fetch_models.sh 下載到 app/models（不進 git）
val modelsDir = file("models")
val generatedAssets = layout.buildDirectory.dir("generated/speakbible-assets")

android {
    namespace = "tw.speakbible.app"
    compileSdk = 35

    defaultConfig {
        // 上架用的套件名稱（第一次上傳 Play 後不能再改）。程式碼的 namespace 維持原樣，不影響使用者。
        applicationId = "tw.speechbible.app"
        minSdk = 26
        targetSdk = 35
        // Play 上架版由 AAB 流程指定 SPEECHBIBLE_VERSION_CODE（每次上傳都要比上一次大）
        versionCode = (System.getenv("SPEECHBIBLE_VERSION_CODE") ?: System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        // 版號：直接用 VERSION 檔（例如 1.3.58）。只有發給使用者之後才把 VERSION 加一，
        // 測試打包沿用同一個版號；建置編號只放在 versionCode（讓新包能蓋過舊包）。
        versionName = rootProject.file("VERSION").readText().trim()
        // 手機只需要 arm64；模擬器測試（-PdeviceTest）另外放 x86_64，讓模擬器直接執行、不經 ARM 轉譯
        ndk { abiFilters += if (project.hasProperty("deviceTest")) listOf("arm64-v8a", "x86_64") else listOf("arm64-v8a") }
        resourceConfigurations += listOf("zh-rTW", "zh")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        getByName("debug") {
            // 固定的 debug 金鑰：每次打包的 APK 都能直接覆蓋安裝，保留設定
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // Google Play 上傳金鑰：金鑰檔與密碼只從環境變數讀（GitHub Secrets），不放進 repo
        val uploadStore = System.getenv("UPLOAD_KEYSTORE_FILE")
        if (!uploadStore.isNullOrEmpty()) create("upload") {
            storeFile = file(uploadStore)
            storePassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("UPLOAD_KEY_ALIAS")
            keyPassword = System.getenv("UPLOAD_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
            // 縮小 APK：移除用不到的程式碼與資源
            // 裝置測試（-PdeviceTest）不縮小，測試程式才能直接呼叫 App 內部類別
            val shrink = !project.hasProperty("deviceTest")
            isMinifyEnabled = shrink
            isShrinkResources = shrink
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildTypes {
        release {
            // 上架版：不可除錯、縮小程式碼；有上傳金鑰才簽章
            signingConfig = signingConfigs.findByName("upload")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures { compose = true; buildConfig = true }

    sourceSets["main"].assets.srcDir(generatedAssets)

    androidResources {
        // 模型不壓縮（直接讀取、壓了也小不了）；文字檔讓 APK 壓縮
        noCompress += listOf("onnx", "bin", "fst")
    }
    packaging {
        jniLibs {
            // 壓縮原生函式庫：APK 下載小很多（安裝時解開，執行速度不變）
            useLegacyPackaging = true
            // sherpa-onnx 的 C／C++ API 函式庫 App 用不到（Kotlin 只載入 sherpa-onnx-jni 與 onnxruntime）
            excludes += listOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so")
        }
    }
}

val copyBibleAssets by tasks.registering(Copy::class) {
    from(rootProject.file("data/generated")) {
        into("bible")
        include("bible.tsv", "t2s.tsv", "pinyin.tsv", "manifest.json")
    }
    // 語音辨識（串流 Zipformer CTC 中文 int8）
    from(modelsDir.resolve("asr")) {
        into("asr")
        include("model.int8.onnx", "tokens.txt")
    }
    into(generatedAssets)
    doFirst {
        check(modelsDir.resolve("asr/model.int8.onnx").exists()) { "缺少模型：請先執行 scripts/fetch_models.sh" }
    }
}
tasks.named("preBuild") { dependsOn(copyBibleAssets) }

dependencies {
    implementation(project(":core"))
    implementation(files("models/sherpa-onnx.aar"))

    val composeBom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // Google Play 內購（贊助）
    implementation("com.android.billingclient:billing:9.1.0")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
}
