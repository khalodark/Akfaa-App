package com.khalodark.akfaaapp.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType

/**
 * Applied to the root project. Registers `checkModuleDependencies`, which fails the build when a project
 * dependency breaks [ModuleDependencyRules], and wires it into `check`.
 */
class ModuleRulesConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        require(this == rootProject) { "akfaa.module.rules must be applied to the root project" }
        pluginManager.apply("base")

        val graph = provider {
            subprojects
                .filter { it.buildFile.exists() }
                .associate { project ->
                    project.path to project.configurations
                        .filter { ModuleDependencyRules.isCheckedConfiguration(it.name) }
                        .flatMap { configuration -> configuration.dependencies.withType<ProjectDependency>() }
                        .map { it.path }
                        .toSet()
                }
        }

        val checkTask = tasks.register<CheckModuleDependenciesTask>("checkModuleDependencies") {
            group = "verification"
            description = "Fails when a module depends on a module that ARCHITECTURE.md §2.1 forbids."
            dependencyGraph.set(graph)
        }
        tasks.named("check") { dependsOn(checkTask) }
    }
}

/** `checkModuleDependencies`: fails the build when the module graph breaks [ModuleDependencyRules]. */
abstract class CheckModuleDependenciesTask : DefaultTask() {
    @get:Input
    abstract val dependencyGraph: MapProperty<String, Set<String>>

    /** Checks the graph and lists every violation in the failure message. */
    @TaskAction
    fun verify() {
        val violations = ModuleDependencyRules.violations(dependencyGraph.get())
        if (violations.isNotEmpty()) {
            throw GradleException(
                "Module dependency rules violated:\n" + violations.joinToString("\n") { " - ${it.message}" },
            )
        }
        logger.lifecycle("Module dependency rules: ${dependencyGraph.get().size} modules checked, no violations.")
    }
}
