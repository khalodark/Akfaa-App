package com.khalodark.akfaaapp.client.core.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.readBytes

/**
 * Desktop [SecureStore]: one AES-256-GCM file per entry in [directory], named by a hash of the key, with
 * the key name as associated data. The AES key is a separate file. All files are owner-only where the
 * file system supports POSIX permissions. This keeps tokens from other OS users and from casual reading,
 * not from malware running as the same user (an OS credential store would need a library; SECURITY.md §4).
 */
class EncryptedFileSecureStore(private val directory: Path) : SecureStore {
    private val random = SecureRandom()

    override suspend fun get(key: String): String? = withContext(Dispatchers.IO) {
        val file = entryFile(key)
        if (!file.exists()) return@withContext null
        runCatching {
            val bytes = file.readBytes()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            cipher.updateAAD(key.encodeToByteArray())
            cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
        }.getOrNull()
    }

    override suspend fun put(key: String, value: String) = withContext(Dispatchers.IO) {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(key.encodeToByteArray())
        writeOwnerOnly(entryFile(key), iv + cipher.doFinal(value.encodeToByteArray()))
    }

    override suspend fun remove(key: String) {
        withContext(Dispatchers.IO) { entryFile(key).deleteIfExists() }
    }

    private fun entryFile(key: String): Path {
        val name = MessageDigest.getInstance("SHA-256").digest(key.encodeToByteArray())
            .joinToString("") { "%02x".format(it) }
        return directory.resolve("$name.enc")
    }

    /** The AES key, created on first use. */
    @Synchronized
    private fun secretKey(): SecretKeySpec {
        val file = directory.resolve(KEY_FILE)
        if (!file.exists()) writeOwnerOnly(file, ByteArray(KEY_BYTES).also(random::nextBytes))
        return SecretKeySpec(file.readBytes(), "AES")
    }

    /** Writes through an owner-only temporary file and moves it into place, so readers never see half a file. */
    private fun writeOwnerOnly(target: Path, bytes: ByteArray) {
        Files.createDirectories(directory)
        val temp = Files.createTempFile(directory, "tmp", ".part")
        runCatching { Files.setPosixFilePermissions(temp, PosixFilePermissions.fromString("rw-------")) }
        Files.write(temp, bytes)
        try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_FILE = "store.key"
        const val KEY_BYTES = 32
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
