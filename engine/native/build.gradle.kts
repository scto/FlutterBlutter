import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.nio.file.Files
import java.nio.file.StandardCopyOption

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.flutterblutter.engine.jni"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared")
                cppFlags += "-std=c++17"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":engine:api"))
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.truth)
}

val syncBlutterTermuxAssets by tasks.registering {
    notCompatibleWithConfigurationCache("Synchronizes the Frida template and removes legacy packaged engines.")

    val termuxRoot = rootDir.parentFile.resolve("blutter/blutter-termux")
    val jniDir = layout.projectDirectory.dir("src/main/jniLibs/arm64-v8a").asFile
    val assetsDir = layout.projectDirectory.dir("src/main/assets/blutter").asFile

    val fridaTemplate = termuxRoot.resolve("blutter/frida.template.js")
    if (fridaTemplate.isFile) inputs.file(fridaTemplate)
    outputs.dir(jniDir)
    outputs.dir(assetsDir)

    doLast {
        assetsDir.mkdirs()
        // Dynamic engines run inside Mini Termux and use the rootfs libraries.
        // Remove files left by older builds so they cannot be packaged again.
        listOf(
            "libblutter_cli_3_12_1.so",
            "libcapstone.so",
            "libicuuc.so.78", "libicudata.so.78", "libicui18n.so.78",
            "libicuuc78.so", "libicudata78.so", "libicui18n78.so",
        ).forEach { jniDir.resolve(it).delete() }

        if (fridaTemplate.isFile) {
            Files.copy(
                fridaTemplate.toPath(),
                assetsDir.resolve("frida.template.js").toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}

val verifyMiniTermuxRootfs by tasks.registering {
    val rootfs = layout.projectDirectory.file("src/main/assets/toolchain/mini-termux-rootfs.zip")
    inputs.file(rootfs)
    doLast {
        val file = rootfs.asFile
        check(file.isFile && file.length() > 50L * 1024L * 1024L) {
            "Mini Termux rootfs is missing. Run: python tools/build_toolchain.py --output engine/native/src/main/assets/toolchain/mini-termux-rootfs.zip"
        }
    }
}

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(syncBlutterTermuxAssets)
    dependsOn(verifyMiniTermuxRootfs)
}
