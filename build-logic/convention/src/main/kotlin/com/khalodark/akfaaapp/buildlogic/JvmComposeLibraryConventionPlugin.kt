package com.khalodark.akfaaapp.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

/** Desktop-only (JVM) Compose library, used by the admin-only client module. */
class JvmComposeLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        pluginManager.apply(JvmLibraryConventionPlugin::class.java)
        pluginManager.apply("org.jetbrains.compose")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

        dependencies {
            add("implementation", libs.library("compose-runtime"))
            add("implementation", libs.library("compose-foundation"))
            add("implementation", libs.library("compose-material3"))
            add("implementation", libs.library("compose-ui"))
            add("implementation", libs.library("compose-components-resources"))
        }
    }
}
