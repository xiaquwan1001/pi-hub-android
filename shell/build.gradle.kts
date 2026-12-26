buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // 与 pi-hub-android 同口径：把 AGP 9 内置 Kotlin (2.2.10) 对齐到 2.2.21（本机缓存/CI 同版本）。
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.2.21")
    }
}

plugins {
    // AGP 9 自带 Kotlin 编译，复用同一条 Android/Gradle 工具链。
    id("com.android.application") version "9.5.3" apply false
}
