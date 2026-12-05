plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    // 測試直接讀 data/generated 的經文與字表
    systemProperty("speakbible.data", rootProject.file("data/generated").absolutePath)
    systemProperty("speakbible.testdata", rootProject.file("data/test").absolutePath)
    systemProperty("speakbible.extra", (project.findProperty("asrCompare") as String?) ?: "")
    maxHeapSize = "2g"
    testLogging { events("failed"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
