pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "AkfaaApp"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

// Module structure: docs/ARCHITECTURE.md §2. Dependency rules are enforced by checkModuleDependencies.
include(
    ":shared:domain",
    ":shared:api-contract",
)
include(
    ":client:core:common",
    ":client:core:network",
    ":client:core:database",
    ":client:core:sync",
    ":client:core:platform",
    ":client:core:designsystem",
    ":client:core:localization",
    ":client:data",
    ":client:feature:auth",
    ":client:customer",
    ":client:provider",
    ":client:admin",
)
include(
    ":apps:customer",
    ":apps:customer:androidApp",
    ":apps:provider",
    ":apps:provider:androidApp",
    ":apps:admin-desktop",
)
include(
    ":backend:app",
    ":backend:api",
    ":backend:application",
    ":backend:infrastructure",
    ":backend:migrations",
)
