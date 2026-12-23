plugins {
    id("com.android.application")
    // AGP 9 的 built-in Kotlin 接管编译：org.jetbrains.kotlin.android 在 AGP 9 上会直接报
    // "no longer required / cannot add extension with name 'kotlin'"。
    id("org.jetbrains.kotlin.plugin.compose")
}

/**
 * release 签名（PLAN mobile-r4 C1）：只从 env 取，keystore 与密码绝不入库。
 * 四个变量不齐 / keystore 文件不存在 → [releaseSigningMissing] 非空，assembleRelease 明确失败
 * （见本文件末尾的 checkReleaseSigning），禁止静默产出 app-release-unsigned.apk。
 */
val releaseKeystorePath = System.getenv("PIHUB_KEYSTORE")?.trim().orEmpty()
val releaseStorePassword = System.getenv("PIHUB_STORE_PASSWORD")?.trim().orEmpty()
val releaseKeyAlias = System.getenv("PIHUB_KEY_ALIAS")?.trim()?.ifBlank { "mykey" } ?: "mykey"
val releaseKeyPassword = System.getenv("PIHUB_KEY_PASSWORD")?.trim().orEmpty()

val releaseSigningMissing: List<String> = buildList {
    when {
        releaseKeystorePath.isEmpty() -> add("PIHUB_KEYSTORE")
        !File(releaseKeystorePath).exists() -> add("PIHUB_KEYSTORE（文件不存在：$releaseKeystorePath）")
    }
    if (releaseStorePassword.isEmpty()) add("PIHUB_STORE_PASSWORD")
    if (releaseKeyPassword.isEmpty()) add("PIHUB_KEY_PASSWORD")
}

android {
    namespace = "dev.pi.hub"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.pi.hub"
        minSdk = 26
        targetSdk = 35
        versionCode = 101
        versionName = "0.65.0"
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
            // 缺 env 时为 null：构建在打包前就被 checkReleaseSigning 拦下，不会产出未签名包
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            // 默认与 release 同 applicationId（历史上如此，同签名的 `adb install -r` 才能覆盖）。
            // 本机若已装**CI 签名**的 release 包（签名不同 ⇒ 覆盖必失败），要装带取证日志的 debug 包且不动
            // 已装数据时，用：
            //   ./gradlew :app:assembleDebug -Ppihub.debugSuffix=.debug
            // 这样包名变 `dev.pi.hub.debug`，与旧包共存（旧包数据不动；代价是得为新包重新配一次主机）。
            applicationIdSuffix = providers.gradleProperty("pihub.debugSuffix").orNull ?: ""
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // AGP 9 删掉了 android.kotlinOptions{}：jvmTarget 默认取 compileOptions.targetCompatibility（17）。
    buildFeatures {
        compose = true
        // 「关于」段的版本号来自 BuildConfig.VERSION_NAME / VERSION_CODE（C6）
        buildConfig = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }
}

/**
 * `app/src/main/assets/CHANGELOG.md`（PLAN update-settings-r1 §2.7）：「关于 → 本版更新内容」的离线真源。
 * 从**仓根** `CHANGELOG.md` 复制，生成物进 `.gitignore`（不手改、不双份维护）；`:app:preBuild` 依赖它，
 * 所以 assemble/test 之前一定是最新的一份。
 */
val copyChangelog = tasks.register<Copy>("copyChangelog") {
    from(rootProject.file("CHANGELOG.md"))
    into(layout.projectDirectory.dir("src/main/assets"))
    rename { "CHANGELOG.md" }
}
tasks.named("preBuild") { dependsOn(copyChangelog) }

/** release 打包前置检查：缺 env 时给出变量名清单并让构建失败（C1）。 */
// 不用 `by tasks.registering`：该委托语法在 Gradle 9 已废弃（Gradle 10 移除）。
val checkReleaseSigning = tasks.register("checkReleaseSigning") {
    doLast {
        if (releaseSigningMissing.isNotEmpty()) {
            throw GradleException(
                "release 签名缺少环境变量：" + releaseSigningMissing.joinToString(", ") +
                    "（keystore 路径/密码只从 env 注入，见 scripts/release-android.sh）"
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
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
