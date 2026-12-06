plugins {
    alias(libs.plugins.akfaa.kmp.library)
}

// Room KMP (ADR-007). The KSP compiler and the androidx.room3 plugin are added with the first entity (Phase 8).
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.client.core.common)
            implementation(libs.room.runtime)
            implementation(libs.androidx.sqlite.bundled)
        }
    }
}
