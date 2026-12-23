package io.github.clementgre.inkey.relay

import android.content.Context
import androidx.core.content.edit
import io.github.clementgre.inkey.ai.KeyVault
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class RelayAlias(
    val id: Long,
    val address: String,
    val description: String,
    val generatedFor: String,
    val usedOn: String,
    val enabled: Boolean,
) {
    /** Whether this alias belongs to [site], judged from the labels Relay and Firefox fill in. */
    fun matches(site: String): Boolean {
        val s = site.lowercase()
        return listOf(description, generatedFor, usedOn).any { it.lowercase().contains(s) }
    }

    /** A short name to show next to the address. */
    val label: String get() = description.ifBlank { generatedFor.ifBlank { usedOn.split(',').firstOrNull().orEmpty() } }
}

class RelayException(message: String) : IOException(message)

/**
 * Firefox Relay's REST API (https://relay.firefox.com/api/v1/), with the user's API key from
 * Relay's settings page. The same calls Firefox and Bitwarden use to create masks.
 */
object RelayApi {
    private const val BASE = "https://relay.firefox.com/api/v1"

    fun list(key: String): List<RelayAlias> {
        val arr = JSONArray(request("GET", "$BASE/relayaddresses/", key, null))
        return (0 until arr.length()).map { parse(arr.getJSONObject(it)) }
    }

    fun create(key: String, site: String): RelayAlias {
        val body = JSONObject()
            .put("enabled", true)
            .put("description", site)
            .put("generated_for", site)
            .put("used_on", site)
        return parse(JSONObject(request("POST", "$BASE/relayaddresses/", key, body.toString())))
    }

    private fun parse(o: JSONObject) = RelayAlias(
        id = o.optLong("id"),
        address = o.optString("full_address"),
        description = o.optString("description"),
        generatedFor = o.optString("generated_for"),
        usedOn = o.optString("used_on"),
        enabled = o.optBoolean("enabled", true),
    )

    private fun request(method: String, url: String, key: String, body: String?): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("Authorization", "Token $key")
            c.setRequestProperty("Accept", "application/json")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = runCatching { JSONObject(text).optString("detail") }.getOrNull().orEmpty()
                throw RelayException(
                    when (code) {
                        401, 403 -> "Relay refused the API key"
                        else -> "Relay error $code ${detail.take(80)}".trim()
                    },
                )
            }
            return text
        } finally {
            c.disconnect()
        }
    }
}

/** The API key, encrypted with a key that never leaves Android's keystore, plus a cache of aliases. */
class RelayStore(context: Context) {
    private val prefs = context.getSharedPreferences("inkey_relay", Context.MODE_PRIVATE)
    private val vault = KeyVault("inkey_relay_key")

    var apiKey: String?
        get() = prefs.getString("key", null)?.let { vault.decrypt(it) }
        set(value) = prefs.edit {
            if (value.isNullOrBlank()) remove("key") else putString("key", vault.encrypt(value.trim()))
        }

    val hasKey get() = prefs.contains("key")

    var cached: List<RelayAlias>
        get() = runCatching {
            val arr = JSONArray(prefs.getString("aliases", "[]"))
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                RelayAlias(o.getLong("id"), o.getString("a"), o.optString("d"), o.optString("g"), o.optString("u"), o.optBoolean("e", true))
            }
        }.getOrDefault(emptyList())
        set(value) = prefs.edit {
            putString(
                "aliases",
                JSONArray(
                    value.map {
                        JSONObject().put("id", it.id).put("a", it.address).put("d", it.description)
                            .put("g", it.generatedFor).put("u", it.usedOn).put("e", it.enabled)
                    },
                ).toString(),
            )
        }
}
