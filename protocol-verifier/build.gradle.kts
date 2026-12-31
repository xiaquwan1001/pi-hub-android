import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import javax.xml.parsers.DocumentBuilderFactory

// 独立入口也沿用 AGP 已解析的注解版本，避免离线另取 KGP 间接请求的 2.27.0。
buildscript {
    dependencies {
        constraints {
            classpath("com.google.errorprone:error_prone_annotations:2.36.0")
        }
    }
}

plugins {
    kotlin("jvm")
}

kotlin.compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

// 仅编译纯 Kotlin。共享协议实现从 legacy-compat 的 Api/ViewModel/... 源文件按显式 region 摘出，
// 两个编译目标只维护一份实现；生成表、测试源码与资源均在本模块。
val legacy = layout.projectDirectory.dir("../legacy-compat/src")
val mainPackage = legacy.dir("main/java/dev/pi/hub")
val sharedSources = tasks.register("sharedProtocolSources") {
    val fragments = listOf("Api", "ViewModel", "AttachmentIntent", "DrawerRows", "WorkspaceTier")
        .map { mainPackage.file("$it.kt") }
    val output = layout.buildDirectory.dir("generated/sources/protocol")
    inputs.files(fragments).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(output)
    doLast {
        val dir = output.get().asFile.resolve("dev/pi/hub")
        dir.mkdirs()
        for (input in fragments) {
            val file = input.asFile
            val code = StringBuilder()
            var inside = false
            file.forEachLine { line ->
                when (line) {
                    "// region protocol-verifier" -> {
                        check(!inside) { "Nested protocol-verifier region in $file" }
                        inside = true
                        code.appendLine()
                    }
                    "// endregion protocol-verifier" -> {
                        check(inside) { "Unexpected protocol-verifier end in $file" }
                        inside = false
                    }
                    else -> if (inside) code.appendLine(line)
                }
            }
            check(!inside && code.isNotBlank()) { "Missing or incomplete protocol-verifier region in $file" }
            dir.resolve(file.name).writeText("package dev.pi.hub\n$code")
        }
    }
}

val suites = mapOf(
    "FixtureProtocolTest" to 3,
    "StreamProtocolTest" to 13,
    "EpochResetTest" to 4,
    "ProtocolPathsTest" to 7,
    "SharedConstantsTest" to 2,
)

kotlin.sourceSets.main { kotlin.srcDir(sharedSources) }

// 仅补入完整的纯 Kotlin 源文件，不引入 Android 依赖。
tasks.named<KotlinCompile>("compileKotlin") {
    source(mainPackage.asFileTree.matching {
        include("ProtocolPaths.kt", "Strings.kt", "StringsZhCn.kt", "StringsEn.kt")
    })
}
val tests = suites.keys.map { layout.projectDirectory.file("src/test/kotlin/dev/pi/hub/$it.kt").asFile }

// 迁移后的协议测试；缺源文件、空跑（包括 NO-SOURCE）、少用例或跳过均不能绿。
val verifyProtocolResults = tasks.register("verifyProtocolResults") {
    val expected = suites
    val results = layout.buildDirectory.dir("test-results/test")
    dependsOn(tasks.test)
    tests.forEach { inputs.file(it) }
    inputs.dir(results)
    doLast {
        val parser = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newDocumentBuilder()
        for ((name, count) in expected) {
            val report = results.get().file("TEST-dev.pi.hub.$name.xml").asFile
            check(report.isFile) { "Missing $report" }
            val suite = parser.parse(report).documentElement
            check(suite.getAttribute("name") == "dev.pi.hub.$name" &&
                suite.getAttribute("tests").toInt() >= count &&
                suite.getAttribute("skipped") == "0") { "Incomplete $name (expected at least $count): $report" }
        }
    }
}

tasks.test {
    useJUnit()
    reports.junitXml.required.set(true)
    finalizedBy(verifyProtocolResults)
}
