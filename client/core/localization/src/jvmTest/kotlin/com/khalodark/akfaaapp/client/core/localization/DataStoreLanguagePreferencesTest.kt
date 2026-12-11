package com.khalodark.akfaaapp.client.core.localization

import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DataStoreLanguagePreferencesTest {
    private val directory = Files.createTempDirectory("language")

    @OptIn(ExperimentalPathApi::class)
    @AfterTest
    fun cleanUp() = directory.deleteRecursively()

    @Test
    fun `nothing is saved at first`() = runTest {
        assertNull(DataStoreLanguagePreferences.create(directory.toString(), backgroundScope).load())
    }

    @Test
    fun `a saved language is read back after the app restarts`() = runTest {
        val firstRun = kotlinx.coroutines.CoroutineScope(coroutineContext + kotlinx.coroutines.Job())
        DataStoreLanguagePreferences.create(directory.toString(), firstRun).save(AppLanguage.Arabic)
        firstRun.coroutineContext[kotlinx.coroutines.Job]!!.cancel()

        assertEquals(AppLanguage.Arabic, DataStoreLanguagePreferences.create(directory.toString(), backgroundScope).load())
    }

    @Test
    fun `saving no language clears the choice`() = runTest {
        val preferences = DataStoreLanguagePreferences.create(directory.toString(), backgroundScope)
        preferences.save(AppLanguage.English)

        preferences.save(null)

        assertNull(preferences.load())
    }
}
