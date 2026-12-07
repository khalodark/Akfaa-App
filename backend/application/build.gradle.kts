plugins {
    alias(libs.plugins.akfaa.jvm.library)
    `java-test-fixtures`
}

// Use cases, transactions, authorization policies and the ports that infrastructure implements.
// Test fixtures hold fakes of those ports (for example MutableClock) for the other backend modules' tests.
dependencies {
    api(projects.shared.domain)
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.kotlinx.coroutines.test)
}
