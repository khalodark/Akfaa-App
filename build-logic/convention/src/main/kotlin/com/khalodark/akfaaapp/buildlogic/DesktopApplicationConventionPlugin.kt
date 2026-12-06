package com.khalodark.akfaaapp.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.jetbrains.compose.ComposeExtension
import org.jetbrains.compose.desktop.DesktopExtension
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

/**
 * Compose Desktop application with native distributions (DMG, MSI, DEB).
 * The module sets `mainClass` and `packageName`.
 */
class DesktopApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        pluginManager.apply("org.jetbrains.kotlin.jvm")
        pluginManager.apply("org.jetbrains.compose")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

        extensions.configure<KotlinJvmProjectExtension> {
            jvmToolchain(libs.intVersion("jvm-toolchain"))
        }

        val desktop = extensions.getByType<ComposeExtension>().extensions.getByType<DesktopExtension>()
        desktop.application {
            nativeDistributions {
                targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
                packageVersion = DESKTOP_PACKAGE_VERSION
            }
        }

        dependencies {
            // Compose Desktop artifacts bundle every OS's native binaries; packaging strips the others.
            add("implementation", libs.library("compose-runtime"))
            add("implementation", libs.library("compose-foundation"))
            add("implementation", libs.library("compose-material3"))
            add("implementation", libs.library("compose-ui"))
            add("implementation", libs.library("compose-components-resources"))
            add("implementation", libs.library("kotlinx-coroutines-swing"))
            add("testImplementation", libs.library("kotlin-test"))
        }

        tasks.withType<Test>().configureEach { useJUnitPlatform() }
    }

    private companion object {
        /** Native installers require MAJOR > 0. Real versions come from CI tags (CI_CD.md §4). */
        const val DESKTOP_PACKAGE_VERSION = "1.0.0"
    }
}
