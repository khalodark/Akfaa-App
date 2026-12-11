package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.application.jobs.BlobStorage
import com.khalodark.akfaaapp.backend.application.jobs.UploadSlot
import kotlin.time.Instant

/**
 * Stand-in until object storage is chosen: hands out a slot on the reserved `.invalid` domain, so
 * clients can be built against the flow but no upload can succeed by accident.
 */
object UnconfiguredBlobStorage : BlobStorage {
    override suspend fun uploadSlot(blobKey: String, mime: String, bytes: Long, expiresAt: Instant) =
        UploadSlot(blobKey, "https://object-storage.invalid/$blobKey", mapOf("Content-Type" to mime), expiresAt)
}
