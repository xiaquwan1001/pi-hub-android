plugins {
    // AGP 9 自带 Kotlin 编译（built-in Kotlin），不再需要 org.jetbrains.kotlin.android；
    // compose 编译器插件仍要显式声明，它的版本同时把内置 KGP 对齐到 2.2.21。
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
}
