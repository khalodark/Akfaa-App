package com.khalodark.akfaaapp.buildlogic

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Runs the real Gradle task against a throwaway build to prove that `check` fails on a forbidden edge. */
class CheckModuleDependenciesTaskTest {

    private val projectDir: File = createTempDirectory("module-rules").toFile()

    @AfterTest
    fun cleanUp() {
        projectDir.deleteRecursively()
    }

    @Test
    fun `check fails when shared domain depends on another module`() {
        writeBuild(domainDependsOn = ":shared:api-contract")

        val result = runner().buildAndFail()

        assertEquals(TaskOutcome.FAILED, result.task(":checkModuleDependencies")?.outcome)
        assertTrue(":shared:domain must not depend on :shared:api-contract" in result.output, result.output)
    }

    @Test
    fun `check passes when every dependency is allowed`() {
        writeBuild(domainDependsOn = null)

        val result = runner().build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":checkModuleDependencies")?.outcome)
    }

    private fun runner(): GradleRunner = GradleRunner.create()
        .withProjectDir(projectDir)
        .withPluginClasspath()
        .withArguments("check", "--stacktrace")

    private fun writeBuild(domainDependsOn: String?) {
        projectDir.resolve("settings.gradle.kts").writeText(
            """
            rootProject.name = "rules-fixture"
            include(":shared:domain", ":shared:api-contract")
            """.trimIndent(),
        )
        projectDir.resolve("build.gradle.kts").writeText("""plugins { id("akfaa.module.rules") }""")
        projectDir.resolve("shared/api-contract").mkdirs()
        projectDir.resolve("shared/api-contract/build.gradle.kts").writeText(
            """
            plugins { `java-library` }
            """.trimIndent(),
        )
        projectDir.resolve("shared/domain").mkdirs()
        val dependency = domainDependsOn?.let { """dependencies { implementation(project("$it")) }""" }.orEmpty()
        projectDir.resolve("shared/domain/build.gradle.kts").writeText("plugins { `java-library` }\n$dependency")
    }
}
