plugins {
    alias(libs.plugins.akfaa.jvm.library)
}

// Use cases, transactions, authorization policies and the ports that infrastructure implements.
dependencies {
    api(projects.shared.domain)
}
