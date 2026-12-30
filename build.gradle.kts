// 只提供 Android library 与其内置 Kotlin 编译链；正式 APK 由独立的 shell 工程构建。
buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath("com.android.tools.build:gradle:9.5.3")
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.2.21")
    }
}
