plugins {
    alias(libs.plugins.akfaa.jvm.library)
}

// Flyway SQL migrations in src/main/resources/db/migration (docs/DATABASE.md). Forward-only:
// never edit a migration that has been applied anywhere; add a new one instead.
