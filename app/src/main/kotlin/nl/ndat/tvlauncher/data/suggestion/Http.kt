package nl.ndat.tvlauncher.data.suggestion

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.net.HttpURLConnection
import java.net.URL

internal object Http {
	private val json = Json { ignoreUnknownKeys = true }

	suspend fun getJson(url: String, headers: Map<String, String> = emptyMap()): JsonElement =
		withContext(Dispatchers.IO) {
			val connection = URL(url).openConnection() as HttpURLConnection
			try {
				connection.connectTimeout = 10_000
				connection.readTimeout = 15_000
				connection.setRequestProperty("Accept", "application/json")
				headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }

				val code = connection.responseCode
				if (code !in 200..299) error("HTTP $code for ${url.substringBefore('?')}")

				json.parseToJsonElement(connection.inputStream.bufferedReader().use { it.readText() })
			} finally {
				connection.disconnect()
			}
		}
}

// Small helpers to read untyped JSON without declaring every API model
internal fun JsonElement?.obj(key: String): JsonObject? = (this as? JsonObject)?.get(key) as? JsonObject
internal fun JsonElement?.arr(key: String): JsonArray = (this as? JsonObject)?.get(key) as? JsonArray ?: JsonArray(emptyList())
internal fun JsonElement?.str(key: String): String? = ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.contentOrNull
internal fun JsonElement?.num(key: String): Double? = ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.doubleOrNull
internal fun JsonElement?.bool(key: String): Boolean = str(key) == "true"
