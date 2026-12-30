plugins {
    // AGP is already on the root build's classpath. No application, publishing or signing plugin.
    id("com.android.library")
}

android {
    namespace = "dev.pi.hub"
    compileSdk = 35
    defaultConfig {
        minSdk = 26
        // Pinned legacy fallback in AppViewModel (not the shell, not an APK version).
        buildConfigField("String", "VERSION_NAME", "\"0.67.0\"")
        buildConfigField("int", "VERSION_CODE", "105")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Only the verifier's generated table (single generated artifact, never a second copy in C).
    // Assumption: V/src/main/kotlin currently holds only dev/pi/hub/ProtocolGenerated.kt. If the
    // verifier module later adds more sources there, C must keep using only ProtocolGenerated.kt
    // (e.g. via a filtered source set) to avoid compiling verifier-only code twice.
    sourceSets.getByName("main").kotlin.srcDir("../protocol-verifier/src/main/kotlin")
    testOptions.unitTests.all {
        it.systemProperty("compat.module", projectDir.absolutePath)
        it.inputs.files(fileTree("src/main/java"), file("../protocol-verifier/src/main/kotlin/dev/pi/hub/ProtocolGenerated.kt"))
    }
}

androidComponents.beforeVariants(androidComponents.selector().withBuildType("release")) {
    it.enable = false
}

dependencies {
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("junit:junit:4.13.2")
}
