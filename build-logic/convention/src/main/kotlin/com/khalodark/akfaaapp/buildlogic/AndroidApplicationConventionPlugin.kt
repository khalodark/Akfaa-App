package com.khalodark.akfaaapp.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/**
 * Android application shell (AGP built-in Kotlin). The shared UI lives in a KMP module;
 * this module only holds the entry point and packaging configuration.
 */
class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        pluginManager.apply("com.android.application")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

        extensions.configure<ApplicationExtension> {
            namespace = namespaceFromPath()
            compileSdk {
                version = release(libs.intVersion("android-compileSdk")) {
                    minorApiLevel = libs.intVersion("android-compileSdkMinor")
                }
            }
            defaultConfig {
                minSdk = libs.intVersion("android-minSdk")
                targetSdk = libs.intVersion("android-targetSdk")
                versionCode = 1
                versionName = "0.1.0"
            }
            buildFeatures {
                compose = true
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_11
                targetCompatibility = JavaVersion.VERSION_11
            }
            packaging {
                resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
            }
        }

        dependencies {
            add("implementation", libs.library("androidx-activity-compose"))
            add("testImplementation", libs.library("kotlin-test"))
        }
    }
}
