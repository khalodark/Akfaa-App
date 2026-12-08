package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.api.health.ReadinessReport
import com.khalodark.akfaaapp.backend.api.http.Problem
import com.khalodark.akfaaapp.backend.api.http.ProblemCode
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
