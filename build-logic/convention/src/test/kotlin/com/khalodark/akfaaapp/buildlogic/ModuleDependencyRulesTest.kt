package com.khalodark.akfaaapp.buildlogic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ModuleDependencyRulesTest {

    private val validGraph: Map<String, Set<String>> = mapOf(
        ":shared:domain" to emptySet(),
        ":shared:api-contract" to setOf(":shared:domain"),
        ":client:core:common" to setOf(":shared:domain"),
        ":client:core:designsystem" to setOf(":client:core:localization"),
        ":client:core:localization" to emptySet(),
        ":client:data" to setOf(":client:core:network", ":shared:api-contract"),
        ":client:feature:auth" to setOf(":client:data", ":client:core:designsystem"),
        ":client:customer" to setOf(":client:feature:auth", ":client:data"),
        ":client:provider" to setOf(":client:feature:auth"),
        ":client:admin" to setOf(":client:feature:auth"),
        ":apps:customer" to setOf(":client:customer", ":client:core:designsystem"),
        ":apps:customer:androidApp" to setOf(":apps:customer"),
        ":apps:provider" to setOf(":client:provider"),
        ":apps:provider:androidApp" to setOf(":apps:provider"),
        ":apps:admin-desktop" to setOf(":client:admin"),
        ":backend:app" to setOf(":backend:api", ":backend:infrastructure", ":backend:application"),
        ":backend:api" to setOf(":backend:application", ":shared:api-contract"),
        ":backend:application" to setOf(":shared:domain"),
        ":backend:infrastructure" to setOf(":backend:application", ":backend:migrations"),
        ":backend:migrations" to emptySet(),
    )

    @Test
    fun `the architecture's allowed graph has no violations`() {
        assertEquals(emptyList(), ModuleDependencyRules.violations(validGraph))
    }

    @Test
    fun `shared domain depending on anything is a violation`() {
        assertViolation(":shared:domain", ":shared:api-contract")
    }

    @Test
    fun `an app module depending on another app's client module is a violation`() {
        assertViolation(":apps:customer", ":client:provider")
        assertViolation(":apps:admin-desktop", ":client:customer")
    }

    @Test
    fun `one app's client module depending on another's is a violation`() {
        assertViolation(":client:customer", ":client:provider")
        assertViolation(":client:provider", ":client:admin")
    }

    @Test
    fun `a feature depending on another feature or an app module is a violation`() {
        assertViolation(":client:feature:auth", ":client:feature:chat")
        assertViolation(":client:feature:auth", ":client:customer")
    }

    @Test
    fun `clients depending on the backend and the backend depending on clients are violations`() {
        assertViolation(":client:data", ":backend:api")
        assertViolation(":backend:application", ":client:core:common")
    }

    @Test
    fun `backend layers depending outward are violations`() {
        assertViolation(":backend:application", ":backend:infrastructure")
        assertViolation(":backend:application", ":backend:api")
        assertViolation(":backend:api", ":backend:infrastructure")
    }

    @Test
    fun `only the persistence layer may load the migrations`() {
        assertViolation(":backend:api", ":backend:migrations")
        assertViolation(":backend:application", ":backend:migrations")
        assertViolation(":backend:migrations", ":backend:infrastructure")
    }

    @Test
    fun `a module without a rule is a violation`() {
        val violations = ModuleDependencyRules.violations(mapOf(":experimental" to emptySet()))

        assertEquals(1, violations.size)
        assertEquals(":experimental", violations.single().from)
    }

    @Test
    fun `wildcards match nested paths but not the parent itself`() {
        assertTrue(ModuleDependencyRules.matches(":client:core:*", ":client:core:designsystem"))
        assertTrue(!ModuleDependencyRules.matches(":client:core:*", ":client:core"))
        assertTrue(!ModuleDependencyRules.matches(":client:core:*", ":client:corex"))
    }

    @Test
    fun `tooling configurations that link every project are not architectural dependencies`() {
        assertTrue(!ModuleDependencyRules.isCheckedConfiguration("swiftPMDependenciesForLockFilesMetadataClasspathDependencies"))
        assertTrue(ModuleDependencyRules.isCheckedConfiguration("commonMainImplementation"))
        assertTrue(ModuleDependencyRules.isCheckedConfiguration("implementation"))
    }

    private fun assertViolation(from: String, to: String) {
        val violations = ModuleDependencyRules.violations(validGraph + (from to (validGraph[from].orEmpty() + to)))

        assertEquals(listOf(from to to), violations.map { it.from to it.to }, "expected exactly $from -> $to to be rejected")
    }
}
