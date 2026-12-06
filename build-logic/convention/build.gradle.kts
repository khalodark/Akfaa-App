import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `kotlin-dsl`
}

group = "com.khalodark.akfaaapp.buildlogic"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(libs.versions.jvm.toolchain.get().toInt()))
}

kotlin {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_21)
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.compose.compiler.gradlePlugin)

    testImplementation(libs.kotlin.test)
    testImplementation(gradleTestKit())
}

tasks.test {
    useJUnitPlatform()
}

gradlePlugin {
    plugins {
        register("kmpLibrary") {
            id = libs.plugins.akfaa.kmp.library.get().pluginId
            implementationClass = "com.khalodark.akfaaapp.buildlogic.KmpLibraryConventionPlugin"
        }
        register("kmpCompose") {
            id = libs.plugins.akfaa.kmp.compose.get().pluginId
            implementationClass = "com.khalodark.akfaaapp.buildlogic.KmpComposeConventionPlugin"
        }
        register("androidApplication") {
            id = libs.plugins.akfaa.android.application.get().pluginId
            implementationClass = "com.khalodark.akfaaapp.buildlogic.AndroidApplicationConventionPlugin"
        }
        register("desktopApplication") {
            id = libs.plugins.akfaa.desktop.application.get().pluginId
            implementationClass = "com.khalodark.akfaaapp.buildlogic.DesktopApplicationConventionPlugin"
        }
        register("ktorService") {
            id = libs.plugins.akfaa.ktor.service.get().pluginId
            implementationClass = "com.khalodark.akfaaapp.buildlogic.KtorServiceConventionPlugin"
        }
        register("jvmLibrary") {
            id = libs.plugins.akfaa.jvm.library.get().pluginId
            implementationClass = "com.khalodark.akfaaapp.buildlogic.JvmLibraryConventionPlugin"
        }
        register("jvmCompose") {
            id = libs.plugins.akfaa.jvm.compose.get().pluginId
            implementationClass = "com.khalodark.akfaaapp.buildlogic.JvmComposeLibraryConventionPlugin"
        }
        register("moduleRules") {
            id = libs.plugins.akfaa.module.rules.get().pluginId
            implementationClass = "com.khalodark.akfaaapp.buildlogic.ModuleRulesConventionPlugin"
        }
    }
}
