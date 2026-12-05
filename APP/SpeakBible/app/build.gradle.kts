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
        applicationId = "tw.speakbible.app"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
        ndk { abiFilters += listOf("arm64-v8a") }
        resourceConfigurations += listOf("zh-rTW", "zh")
    }

    signingConfigs {
        getByName("debug") {
            // 固定的 debug 金鑰：每次打包的 APK 都能直接覆蓋安裝，保留設定
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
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
        noCompress += listOf("onnx", "bin", "tsv", "fst", "txt")
    }
    packaging {
        jniLibs { useLegacyPackaging = false }
    }
}

val copyBibleAssets by tasks.registering(Copy::class) {
    from(rootProject.file("data/generated")) { into("bible") }
    from(modelsDir.resolve("kokoro")) {
        into("tts/kokoro")
        exclude("lexicon-us-en.txt", "lexicon-gb-en.txt", "README.md")
    }
    from(rootProject.file("data/tts")) { into("tts/extra") }
    from(modelsDir.resolve("asr")) {
        into("asr")
        include("model.int8.onnx", "tokens.txt", "bbpe.model")
    }
    into(generatedAssets)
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
}
