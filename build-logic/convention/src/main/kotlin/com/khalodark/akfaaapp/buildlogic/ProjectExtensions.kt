package com.khalodark.akfaaapp.buildlogic

import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.getByType

/** Root package for every module. Each module's namespace is derived from its Gradle path. */
internal const val BASE_PACKAGE = "com.khalodark.akfaaapp"

/** The `libs` version catalog, which convention plugins cannot reach through generated accessors. */
internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

/** A catalog version as an Int (SDK levels); fails clearly when the alias is missing. */
internal fun VersionCatalog.intVersion(alias: String): Int =
    findVersion(alias).orElseThrow { IllegalStateException("Missing version '$alias' in libs.versions.toml") }
        .requiredVersion
        .toInt()

/** A catalog library; fails clearly when the alias is missing. */
internal fun VersionCatalog.library(alias: String): Provider<MinimalExternalModuleDependency> =
    findLibrary(alias).orElseThrow { IllegalStateException("Missing library '$alias' in libs.versions.toml") }

/**
 * Derives a package/namespace from the Gradle path, for example
 * `:client:core:designsystem` -> `com.khalodark.akfaaapp.client.core.designsystem`.
 */
internal fun Project.namespaceFromPath(): String = namespaceFor(path)

/** `:client:core:design-system` → `com.khalodark.akfaaapp.client.core.designsystem`. */
internal fun namespaceFor(projectPath: String): String =
    projectPath.split(':')
        .filter { it.isNotBlank() }
        .joinToString(separator = ".", prefix = "$BASE_PACKAGE.") { segment ->
            segment.replace("-", "").lowercase()
        }
