package com.khalodark.akfaaapp.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

/** Runnable Ktor server on the JVM (`./gradlew :backend:app:run`). */
class KtorServiceConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        pluginManager.apply(JvmLibraryConventionPlugin::class.java)
        pluginManager.apply("application")

        dependencies {
            add("implementation", libs.library("ktor-server-core"))
            add("implementation", libs.library("ktor-server-netty"))
            add("implementation", libs.library("logback-classic"))
            add("testImplementation", libs.library("ktor-server-test-host"))
        }
    }
}
