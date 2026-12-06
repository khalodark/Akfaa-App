package com.khalodark.akfaaapp.buildlogic

import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Kotlin Multiplatform library for the targets every client and shared module supports:
 * Android, iOS (device + Apple Silicon simulator) and JVM (desktop and backend).
 */
class KmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        pluginManager.apply("com.android.kotlin.multiplatform.library")

        extensions.configure<KotlinMultiplatformExtension> {
            jvmToolchain(libs.intVersion("jvm-toolchain"))
            compilerOptions {
                // expect/actual objects are used for platform locale overrides and services.
                freeCompilerArgs.add("-Xexpect-actual-classes")
            }

            (this as ExtensionAware).extensions.configure<KotlinMultiplatformAndroidLibraryTarget>("android") {
                namespace = namespaceFromPath()
                compileSdk {
                    version = release(libs.intVersion("android-compileSdk")) {
                        minorApiLevel = libs.intVersion("android-compileSdkMinor")
                    }
                }
                minSdk = libs.intVersion("android-minSdk")
                compilerOptions.jvmTarget.set(JvmTarget.JVM_11)
                withHostTest { }
            }

            jvm()
            iosArm64()
            iosSimulatorArm64()

            sourceSets.getByName("commonTest").dependencies {
                implementation(libs.library("kotlin-test"))
            }
        }

        tasks.withType<Test>().configureEach { useJUnitPlatform() }
    }
}
