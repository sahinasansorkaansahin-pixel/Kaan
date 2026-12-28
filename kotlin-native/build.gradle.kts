plugins {
    kotlin("multiplatform") version "2.1.0"
    kotlin("plugin.serialization") version "2.1.0"
}

group = "com.apkmodder"
version = "1.0.0"

repositories {
    mavenCentral()
}

val hostOs = System.getProperty("os.name").lowercase()
val hostArch = System.getProperty("os.arch").lowercase()
val isMingwX64 = hostOs.startsWith("windows")
val isMacOs = hostOs.contains("mac") || hostOs.contains("darwin")
val isArm64 = hostArch.contains("aarch64") || hostArch.contains("arm64")

kotlin {
    val nativeTarget = when {
        isMacOs && isArm64 -> macosArm64("native")
        isMacOs -> macosX64("native")
        isMingwX64 -> mingwX64("native")
        else -> linuxX64("native")
    }

    nativeTarget.apply {
        binaries {
            executable {
                entryPoint = "com.apkmodder.main"
                baseName = "apkmodder"
                if (!isMingwX64) {
                    linkerOpts("-lz")
                }
            }
        }
    }

    sourceSets {
        val nativeMain by getting {
            dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
                implementation("io.ktor:ktor-client-core:3.0.3")
                implementation("io.ktor:ktor-client-content-negotiation:3.0.3")
                implementation("io.ktor:ktor-serialization-kotlinx-json:3.0.3")
                when {
                    isMacOs -> implementation("io.ktor:ktor-client-darwin:3.0.3")
                    else -> implementation("io.ktor:ktor-client-curl:3.0.3")
                }
            }
        }

        val posixMain by creating {
            dependsOn(nativeMain)
        }

        val mingwMain by creating {
            dependsOn(nativeMain)
        }

        val nativeMainSourceSet = nativeMain
        nativeTarget.compilations.getByName("main").defaultSourceSet {
            if (isMingwX64) {
                dependsOn(mingwMain)
            } else {
                dependsOn(posixMain)
            }
        }
        nativeMainSourceSet.kotlin.srcDir("src/nativeMain/kotlin")
    }
}
