package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.api.health.ReadinessReport
import com.khalodark.akfaaapp.backend.api.http.Problem
import com.khalodark.akfaaapp.backend.api.http.ProblemCode
import com.khalodark.akfaaapp.shared.apicontract.admin.ProviderDecisionBody
import com.khalodark.akfaaapp.shared.apicontract.admin.ProviderAccountResponse
import com.khalodark.akfaaapp.shared.apicontract.admin.CliqPaymentBody
import com.khalodark.akfaaapp.shared.apicontract.admin.AdjustmentBody
import com.khalodark.akfaaapp.shared.apicontract.admin.LedgerEntryDto
import com.khalodark.akfaaapp.shared.apicontract.admin.ProviderBalanceResponse
import com.khalodark.akfaaapp.shared.apicontract.admin.LateCheckDto
import com.khalodark.akfaaapp.shared.apicontract.admin.LateCheckListResponse
import com.khalodark.akfaaapp.shared.apicontract.admin.LateCheckResolveBody
import com.khalodark.akfaaapp.shared.apicontract.admin.DisputeDto
import com.khalodark.akfaaapp.shared.apicontract.admin.DisputeListResponse
import com.khalodark.akfaaapp.shared.apicontract.admin.DisputeResolveBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.MediaSlotBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.MediaSlotResponse
import com.khalodark.akfaaapp.shared.apicontract.jobs.MessageBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.MessageDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.MessagePageResponse
import com.khalodark.akfaaapp.shared.apicontract.jobs.MoneyDto
import com.khalodark.akfaaapp.shared.apicontract.realtime.RealtimeCommandDto
import com.khalodark.akfaaapp.shared.apicontract.realtime.RealtimeEventDto
import com.khalodark.akfaaapp.shared.apicontract.catalog.CategoryListResponse
import com.khalodark.akfaaapp.shared.apicontract.catalog.DiscoveryResponse
import com.khalodark.akfaaapp.shared.apicontract.catalog.NearbyProviderDto
import com.khalodark.akfaaapp.shared.apicontract.catalog.ProviderProfileResponse
import com.khalodark.akfaaapp.shared.apicontract.catalog.ReviewDto
import com.khalodark.akfaaapp.shared.apicontract.catalog.WorkingHoursDto
import com.khalodark.akfaaapp.shared.apicontract.catalog.ServiceCategoryDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.LocationDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.CreateJobBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.ProposalBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.ReasonBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.AssignBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.JobEventBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.QuoteBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.RatingBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.DisputeBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.JobResponse
import com.khalodark.akfaaapp.shared.apicontract.jobs.ProposalDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.QuoteDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.TimelineEntryDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.JobDetailResponse
import com.khalodark.akfaaapp.shared.apicontract.jobs.JobPageResponse
import com.khalodark.akfaaapp.shared.apicontract.auth.DevOtpInboxBody
import com.khalodark.akfaaapp.shared.apicontract.auth.DevOtpInboxResponse
import com.khalodark.akfaaapp.shared.apicontract.auth.MeResponse
import com.khalodark.akfaaapp.shared.apicontract.auth.OtpRequestBody
import com.khalodark.akfaaapp.shared.apicontract.auth.OtpRequestedResponse
import com.khalodark.akfaaapp.shared.apicontract.auth.OtpVerifyBody
import com.khalodark.akfaaapp.shared.apicontract.auth.RefreshBody
import com.khalodark.akfaaapp.shared.apicontract.auth.SessionTokensResponse
import com.khalodark.akfaaapp.shared.apicontract.auth.SessionUser
import io.ktor.server.application.Application
import io.ktor.server.application.pluginOrNull
import io.ktor.server.routing.RoutingRoot
import io.ktor.server.routing.getAllRoutes
import io.ktor.server.testing.testApplication
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The OpenAPI document (ADR-016) is written by hand and validated here against the code, so it
 * cannot drift: every route the backend serves is documented, nothing undocumented is served, and
 * the documented schemas match the DTOs.
 */
class OpenApiSpecTest {

    private val spec: JsonObject = Json.parseToJsonElement(
        checkNotNull(javaClass.getResource(OPENAPI_RESOURCE)) { "$OPENAPI_RESOURCE is missing" }.readText(),
    ).jsonObject

    private val httpMethods = setOf("get", "put", "post", "delete", "patch", "head", "options")

    @Test
    fun `the document is OpenAPI 3_1 with a title and version`() {
        assertTrue(spec["openapi"]!!.jsonPrimitive.content.startsWith("3.1."))
        val info = spec["info"]!!.jsonObject
        assertTrue(info["title"]!!.jsonPrimitive.content.isNotBlank())
        assertTrue(info["version"]!!.jsonPrimitive.content.isNotBlank())
    }

    @Test
    fun `documented operations and served routes are the same set`() = testApplication {
        var served = emptySet<String>()
        application {
            module(testAppConfig())
            served = servedOperations()
        }
        startApplication()

        val documented = spec["paths"]!!.jsonObject.flatMap { (path, item) ->
            item.jsonObject.keys.filter { it in httpMethods }.map { "${it.uppercase()} $path" }
        }.toSet()
        assertEquals(documented.sorted(), served.sorted())
    }

    @Test
    fun `every operation has an ID and documents its responses`() {
        spec["paths"]!!.jsonObject.forEach { (path, item) ->
            item.jsonObject.filterKeys { it in httpMethods }.forEach { (method, operation) ->
                val op = operation.jsonObject
                assertTrue(op["operationId"]?.jsonPrimitive?.content?.isNotBlank() == true, "$method $path: operationId")
                assertTrue(op["responses"]!!.jsonObject.isNotEmpty(), "$method $path: responses")
            }
        }
    }

    @Test
    fun `the Problem schema matches the problem DTO and lists every stable code`() {
        val schema = schema("Problem")
        assertSchemaMatches(schema, Problem.serializer())
        val codes = schema["properties"]!!.jsonObject["code"]!!.jsonObject["enum"]!!.jsonArray
            .map { it.jsonPrimitive.content }
        assertEquals(ProblemCode.entries.map { it.code }.sorted(), codes.sorted())
    }

    @Test
    fun `the readiness schema matches its DTO`() {
        assertSchemaMatches(schema("ReadinessReport"), ReadinessReport.serializer())
    }

    @Test
    fun `the auth schemas match the shared DTOs`() {
        mapOf(
            "OtpRequestBody" to OtpRequestBody.serializer(),
            "OtpRequestedResponse" to OtpRequestedResponse.serializer(),
            "OtpVerifyBody" to OtpVerifyBody.serializer(),
            "RefreshBody" to RefreshBody.serializer(),
            "SessionUser" to SessionUser.serializer(),
            "SessionTokensResponse" to SessionTokensResponse.serializer(),
            "MeResponse" to MeResponse.serializer(),
            "DevOtpInboxBody" to DevOtpInboxBody.serializer(),
            "DevOtpInboxResponse" to DevOtpInboxResponse.serializer(),
        ).forEach { (name, serializer) -> assertSchemaMatches(schema(name), serializer) }
    }

    @Test
    fun `the job and admin schemas match the shared DTOs`() {
        mapOf(
            "MoneyDto" to MoneyDto.serializer(),
            "LocationDto" to LocationDto.serializer(),
            "CreateJobBody" to CreateJobBody.serializer(),
            "ProposalBody" to ProposalBody.serializer(),
            "ReasonBody" to ReasonBody.serializer(),
            "AssignBody" to AssignBody.serializer(),
            "JobEventBody" to JobEventBody.serializer(),
            "QuoteBody" to QuoteBody.serializer(),
            "RatingBody" to RatingBody.serializer(),
            "DisputeBody" to DisputeBody.serializer(),
            "JobResponse" to JobResponse.serializer(),
            "ProposalDto" to ProposalDto.serializer(),
            "QuoteDto" to QuoteDto.serializer(),
            "TimelineEntryDto" to TimelineEntryDto.serializer(),
            "JobDetailResponse" to JobDetailResponse.serializer(),
            "JobPageResponse" to JobPageResponse.serializer(),
            "ProviderDecisionBody" to ProviderDecisionBody.serializer(),
            "ProviderAccountResponse" to ProviderAccountResponse.serializer(),
            "CliqPaymentBody" to CliqPaymentBody.serializer(),
            "AdjustmentBody" to AdjustmentBody.serializer(),
            "LedgerEntryDto" to LedgerEntryDto.serializer(),
            "ProviderBalanceResponse" to ProviderBalanceResponse.serializer(),
            "LateCheckDto" to LateCheckDto.serializer(),
            "LateCheckListResponse" to LateCheckListResponse.serializer(),
            "LateCheckResolveBody" to LateCheckResolveBody.serializer(),
            "DisputeDto" to DisputeDto.serializer(),
            "DisputeListResponse" to DisputeListResponse.serializer(),
            "DisputeResolveBody" to DisputeResolveBody.serializer(),
            "MessageBody" to MessageBody.serializer(),
            "MessageDto" to MessageDto.serializer(),
            "MessagePageResponse" to MessagePageResponse.serializer(),
            "MediaSlotBody" to MediaSlotBody.serializer(),
            "MediaSlotResponse" to MediaSlotResponse.serializer(),
            "RealtimeEventDto" to RealtimeEventDto.serializer(),
            "RealtimeCommandDto" to RealtimeCommandDto.serializer(),
            "ServiceCategoryDto" to ServiceCategoryDto.serializer(),
            "CategoryListResponse" to CategoryListResponse.serializer(),
            "NearbyProviderDto" to NearbyProviderDto.serializer(),
            "DiscoveryResponse" to DiscoveryResponse.serializer(),
            "WorkingHoursDto" to WorkingHoursDto.serializer(),
            "ReviewDto" to ReviewDto.serializer(),
            "ProviderProfileResponse" to ProviderProfileResponse.serializer(),
        ).forEach { (name, serializer) -> assertSchemaMatches(schema(name), serializer) }
    }

    private fun schema(name: String) = spec["components"]!!.jsonObject["schemas"]!!.jsonObject[name]!!.jsonObject

    private fun assertSchemaMatches(schema: JsonObject, serializer: KSerializer<*>) {
        val descriptor = serializer.descriptor
        val fields = (0 until descriptor.elementsCount).map(descriptor::getElementName).toSet()
        val requiredFields = (0 until descriptor.elementsCount)
            .filterNot(descriptor::isElementOptional).map(descriptor::getElementName).toSet()
        assertEquals(fields, schema["properties"]!!.jsonObject.keys, "${descriptor.serialName} properties")
        assertEquals(
            requiredFields,
            schema["required"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty(),
            "${descriptor.serialName} required",
        )
    }

    /** "GET /health/live"-style operations from Ktor's routing tree. */
    private fun Application.servedOperations(): Set<String> {
        val routing = checkNotNull(pluginOrNull(RoutingRoot))
        return routing.getAllRoutes().mapNotNull { route ->
            val text = route.toString()
            val method = Regex("""\(method:([A-Z]+)\)""").find(text)?.groupValues?.get(1) ?: return@mapNotNull null
            val path = text.replace(Regex("""/?\([^)]*\)"""), "").ifEmpty { "/" }
            "$method $path"
        }.toSet()
    }

    private companion object {
        const val OPENAPI_RESOURCE = "/openapi/akfaa-api.json"
    }
}
