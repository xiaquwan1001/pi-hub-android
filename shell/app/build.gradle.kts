plugins {
    // AGP 9 built-in Kotlin 编译 .kt（与 pi-hub-android 同口径，不额外声明 kotlin.android）。
    id("com.android.application")
}

/**
 * release 签名（T7 薄壳正式分发）：只从 env 取，keystore 与密码绝不入库。
 * 变量语义与 pi-hub-android 同口径（keystore 路径 / store 密码 / key 密码 / alias，alias 缺省 `mykey`），
 * 但作用在薄壳独立命名空间 `PIHUB_SHELL_*`，与原生端 env 不混用。
 * 四个变量不齐 / keystore 文件不存在 → [releaseSigningMissing] 非空：debug 构建不受影响，
 * assembleRelease 会被 [checkReleaseSigning] 明确拦下，不产出未签名包冒充正式包。
 */
val releaseKeystorePath = System.getenv("PIHUB_SHELL_KEYSTORE")?.trim().orEmpty()
val releaseStorePassword = System.getenv("PIHUB_SHELL_STORE_PASSWORD")?.trim().orEmpty()
val releaseKeyAlias = System.getenv("PIHUB_SHELL_KEY_ALIAS")?.trim()?.ifBlank { "mykey" } ?: "mykey"
val releaseKeyPassword = System.getenv("PIHUB_SHELL_KEY_PASSWORD")?.trim().orEmpty()

val releaseSigningMissing: List<String> = buildList {
    when {
        releaseKeystorePath.isEmpty() -> add("PIHUB_SHELL_KEYSTORE")
        !File(releaseKeystorePath).exists() -> add("PIHUB_SHELL_KEYSTORE（文件不存在：$releaseKeystorePath）")
    }
    if (releaseStorePassword.isEmpty()) add("PIHUB_SHELL_STORE_PASSWORD")
    if (releaseKeyPassword.isEmpty()) add("PIHUB_SHELL_KEY_PASSWORD")
}

android {
    namespace = "dev.pi.hub.shell"
    compileSdk = 35

    defaultConfig {
        // 独立包名：与已装的 release 签名 `dev.pi.hub` 共存，真机验证不覆盖用户已有 App。
        applicationId = "dev.pi.hub.shell"
        minSdk = 26
        targetSdk = 35
        // 发布时在打 tag（`vX.Y.Z`）前 bump，与 tag 版本对齐（D18：复用公开仓 pi-hub-android）。
        versionCode = 20011
        versionName = "2.0.11"
    }

    signingConfigs {
        if (releaseSigningMissing.isEmpty()) {
            create("release") {
                storeFile = File(releaseKeystorePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 缺 env 时为 null：debug 构建照常；release 在打包前被 checkReleaseSigning 拦下。
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }
}

/** release 打包前置检查：缺 env 时列出变量名并让构建失败（避免产出未签名 release 包）。 */
// 不用 `by tasks.registering`：该委托语法在 Gradle 9 已废弃（Gradle 10 移除）。
val checkReleaseSigning = tasks.register("checkReleaseSigning") {
    doLast {
        if (releaseSigningMissing.isNotEmpty()) {
            throw GradleException(
                "release 签名缺少环境变量：" + releaseSigningMissing.joinToString(", ") +
                    "（keystore 路径/密码只从 env 注入，见 README「签名与分发」）"
            )
        }
    }
}

// packageRelease / bundleRelease 才真正产出签名产物：必须挂在它们前面，
// 挂 assembleRelease 会因为依赖先跑完而来不及拦。
tasks.matching { it.name == "packageRelease" || it.name == "bundleRelease" }.configureEach {
    dependsOn(checkReleaseSigning)
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    testImplementation("junit:junit:4.13.2")
}
