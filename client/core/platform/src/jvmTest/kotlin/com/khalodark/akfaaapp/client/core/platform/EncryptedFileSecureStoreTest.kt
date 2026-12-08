package com.khalodark.akfaaapp.client.core.platform

import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import kotlin.io.path.deleteRecursively
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class EncryptedFileSecureStoreTest : SecureStoreContract() {
    private val directory: Path = Files.createTempDirectory("secure-store")

    override fun store(): SecureStore = EncryptedFileSecureStore(directory)

    @OptIn(kotlin.io.path.ExperimentalPathApi::class)
    override fun cleanUp() = directory.deleteRecursively()

    @Test
    fun values_and_key_names_are_not_readable_in_the_files() = runTest {
        store().put("refreshToken", "plain-secret-value")

        directory.listDirectoryEntries().forEach { file ->
            assertFalse("refreshToken" in file.fileName.toString())
            assertFalse("plain-secret-value" in file.readBytes().decodeToString())
        }
    }

    @Test
    fun a_tampered_file_reads_as_null() = runTest {
        store().put("refresh", "value")
        val entry = directory.listDirectoryEntries("*.enc").single()
        entry.writeBytes(entry.readBytes().also { it[it.size - 1] = (it.last() + 1).toByte() })

        assertNull(store().get("refresh"))
    }

    @Test
    fun only_the_owner_may_read_the_files_on_posix_systems() = runTest {
        store().put("refresh", "value")

        directory.listDirectoryEntries().forEach { file ->
            val permissions = runCatching { Files.getPosixFilePermissions(file) }.getOrNull() ?: return@forEach
            assertEquals(setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), permissions, "$file")
        }
    }
}
