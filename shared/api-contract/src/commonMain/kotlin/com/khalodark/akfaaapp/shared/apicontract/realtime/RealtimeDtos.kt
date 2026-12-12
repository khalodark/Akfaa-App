package com.khalodark.akfaaapp.shared.apicontract.realtime

import com.khalodark.akfaaapp.shared.apicontract.jobs.JobResponse
import com.khalodark.akfaaapp.shared.apicontract.jobs.LocationDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.MessageDto
import kotlinx.serialization.Serializable

/**
 * A server → client frame on `/api/v1/realtime`. [type]: `ready` (subscribed), `job.updated` ([job]),
 * `message.new` ([message]), `location.update` ([jobId], [location], [at]) or `error` ([code]).
 */
@Serializable
data class RealtimeEventDto(
    val type: String,
    val job: JobResponse? = null,
    val message: MessageDto? = null,
    val jobId: String? = null,
    val location: LocationDto? = null,
    val at: String? = null,
    val code: String? = null,
)

/** A client → server frame. [type]: `location.share`, sent by the provider while on the way to [jobId]. */
@Serializable
data class RealtimeCommandDto(val type: String, val jobId: String, val location: LocationDto)
