package com.khalodark.akfaaapp.buildlogic

/**
 * The module dependency rules from ARCHITECTURE.md §2.1, as an allowlist.
 *
 * Every module must match exactly one rule. A dependency is allowed only if its target matches one of
 * the rule's allowed patterns. A module without a rule is itself a violation, so new modules must be
 * placed in the architecture explicitly.
 *
 * Patterns are Gradle paths; a trailing `*` matches one or more path segments (`:client:core:*`).
 */
object ModuleDependencyRules {

    /** Which modules [module] (a path or `:prefix:*`) may depend on, and why. */
    data class Rule(val module: String, val allowed: List<String>, val reason: String)

    /** A forbidden dependency from [from] to [to] (null when [from] has no rule at all). */
    data class Violation(val from: String, val to: String?, val message: String)

    private const val SHARED = ":shared:*"
    private const val CORE = ":client:core:*"
    private const val DATA = ":client:data"
    private const val FEATURES = ":client:feature:*"

    private val clientFoundation = listOf(SHARED, CORE, DATA, FEATURES)

    val rules: List<Rule> = listOf(
        Rule(":shared:domain", emptyList(), "the domain depends on nothing"),
        Rule(":shared:api-contract", listOf(":shared:domain"), "DTOs may reference domain value types only"),
        Rule(CORE, listOf(SHARED, CORE), "core modules sit directly on shared"),
        Rule(DATA, listOf(SHARED, CORE), "data implements repositories over core"),
        Rule(FEATURES, listOf(SHARED, CORE, DATA), "features share only through data and core, never another feature"),
        Rule(":client:customer", clientFoundation, "customer features never see provider or admin code"),
        Rule(":client:provider", clientFoundation, "provider features never see customer or admin code"),
        Rule(":client:admin", clientFoundation, "admin features never see customer or provider code"),
        Rule(":apps:customer", clientFoundation + ":client:customer", "the customer app hosts only customer features"),
        Rule(
            ":apps:customer:androidApp",
            clientFoundation + listOf(":client:customer", ":apps:customer"),
            "the customer Android shell hosts only the customer app",
        ),
        Rule(":apps:provider", clientFoundation + ":client:provider", "the provider app hosts only provider features"),
        Rule(
            ":apps:provider:androidApp",
            clientFoundation + listOf(":client:provider", ":apps:provider"),
            "the provider Android shell hosts only the provider app",
        ),
        Rule(":apps:admin-desktop", clientFoundation + ":client:admin", "the admin app hosts only admin features"),
        Rule(
            ":backend:app",
            listOf(":backend:api", ":backend:application", ":backend:infrastructure", SHARED),
            "the backend entry point wires all layers",
        ),
        Rule(":backend:api", listOf(":backend:application", SHARED), "routes call use cases only"),
        Rule(":backend:application", listOf(":shared:domain"), "use cases depend on the domain and their own ports"),
        Rule(
            ":backend:infrastructure",
            listOf(":backend:application", ":shared:domain", ":backend:migrations"),
            "adapters implement application ports; Flyway loads the migrations from the classpath",
        ),
        Rule(":backend:migrations", emptyList(), "migrations are plain SQL"),
    )

    /**
     * Configurations that build tooling fills with every project of the build, so they are not
     * architectural dependencies. Kotlin's SwiftPM import adds one when iOS tasks are scheduled.
     */
    private val toolingConfigurationPrefixes = listOf("swiftPMDependencies")

    /** False for tooling-only configurations, whose dependencies are not part of the module graph. */
    fun isCheckedConfiguration(name: String): Boolean = toolingConfigurationPrefixes.none(name::startsWith)

    /** Returns every violation in [graph], a map of module path to the module paths it depends on. */
    fun violations(graph: Map<String, Set<String>>): List<Violation> =
        graph.toSortedMap().flatMap { (module, dependencies) ->
            val rule = ruleFor(module)
                ?: return@flatMap listOf(
                    Violation(module, null, "$module has no dependency rule. Add one to ModuleDependencyRules."),
                )
            dependencies.filter { it != module }.sorted().mapNotNull { dependency ->
                if (rule.allowed.any { matches(it, dependency) }) {
                    null
                } else {
                    Violation(module, dependency, "$module must not depend on $dependency (${rule.reason}).")
                }
            }
        }

    private fun ruleFor(module: String): Rule? = rules.firstOrNull { it.module == module }
        ?: rules.firstOrNull { matches(it.module, module) }

    /** True when [path] is [pattern], or is under it for a `:prefix:*` pattern. */
    internal fun matches(pattern: String, path: String): Boolean =
        if (pattern.endsWith(":*")) {
            val prefix = pattern.removeSuffix("*")
            path.startsWith(prefix) && path.length > prefix.length
        } else {
            pattern == path
        }
}
