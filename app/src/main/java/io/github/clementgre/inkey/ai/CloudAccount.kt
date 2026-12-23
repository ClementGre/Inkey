package io.github.clementgre.inkey.ai

import android.content.Context
import androidx.core.content.edit
import io.github.clementgre.inkey.settings.Prefs
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The two ways providers talk. Most follow OpenAI's, whoever makes the model. */
enum class CloudFormat(val id: String, val label: String, val address: String, val defaultModel: String) {
    ANTHROPIC("anthropic", "Anthropic", "https://api.anthropic.com", "claude-haiku-5-5"),
    OPENAI("openai", "OpenAI", "https://api.openai.com/v1", ""),
    ;

    companion object {
        // Keys saved before there was a choice were for Anthropic.
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: ANTHROPIC
    }
}

/**
 * The person's AI provider: format, address, model and encrypted API key. They're saved together, away
 * from the other settings, so a key never goes to another address than the one it was entered for.
 */
class CloudAccount(context: Context) {
    private val prefs = context.getSharedPreferences("inkey_cloud", Context.MODE_PRIVATE)
    private val settings = Prefs.of(context)
    private val vault = KeyVault("inkey_cloud_key")

    val isSet get() = prefs.contains(KEY)

    /** Whether it can be asked something. */
    val isReady get() = isSet && model.isNotEmpty()

    val format get() = CloudFormat.of(prefs.getString(FORMAT, null))
    val address get() = prefs.getString(ADDRESS, null) ?: format.address
    val host get() = CloudAddress.host(address)

    var model: String
        // The model used to be one of the settings.
        get() = prefs.getString(MODEL, null) ?: settings.getString("cloudModel", null)?.takeIf { format == CloudFormat.ANTHROPIC } ?: format.defaultModel
        set(value) = prefs.edit { putString(MODEL, value.trim()) }

    /** Changes with the provider and the key, without revealing the key. */
    val stamp: String? get() = prefs.getString(KEY, null)?.let { "${format.id} $address $it" }

    /** The key, "" for a server that needs none, or null if it can't be read. */
    fun key(): String? = prefs.getString(KEY, null)?.let { vault.decrypt(it) }

    /** [address] must come from [CloudAddress.clean]. */
    fun save(format: CloudFormat, address: String, key: String) {
        val encrypted = vault.encrypt(key.trim())
        prefs.edit {
            putString(FORMAT, format.id)
            putString(ADDRESS, address)
            putString(MODEL, format.defaultModel)
            putString(KEY, encrypted)
        }
    }

    fun clear() = prefs.edit { clear() }

    private companion object {
        const val FORMAT = "format"
        const val ADDRESS = "address"
        const val MODEL = "model"
        const val KEY = "key"
    }
}

object CloudAddress {
    class Invalid(message: String) : Exception(message)

    /** What was typed as a full address the requests can be added to. Throws [Invalid] with the reason if it can't be one. */
    fun clean(typed: String, format: CloudFormat): String {
        val text = typed.trim().ifEmpty { format.address }
        val url = (if ("://" in text) text else "https://$text").toHttpUrlOrNull() ?: throw Invalid("This isn't a web address")
        if (url.username.isNotEmpty() || url.query != null) throw Invalid("Enter the address without a name, password or question mark")
        // The key and the text would travel readable by anyone on the way.
        if (!url.isHttps && !isPrivate(url.host)) throw Invalid("The address must start with https, except for a server on your own network")
        val base = url.toString().trimEnd('/').removeSuffix("/chat/completions").removeSuffix("/messages")
        return when (format) {
            // Its library adds the version itself.
            CloudFormat.ANTHROPIC -> base.removeSuffix("/v1")
            CloudFormat.OPENAI -> if (base.toHttpUrlOrNull()?.encodedPath == "/") "$base/v1" else base
        }
    }

    fun host(address: String) = address.toHttpUrlOrNull()?.host ?: address

    /** Whether [host] is this phone or on the same network, going by its name alone. */
    fun isPrivate(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home.arpa")) return true
        val ip = host.split('.').map { it.toIntOrNull() ?: return false }.takeIf { it.size == 4 } ?: return false
        return when (ip[0]) {
            10, 127 -> true
            192 -> ip[1] == 168
            172 -> ip[1] in 16..31
            // Private networks such as Tailscale.
            100 -> ip[1] in 64..127
            else -> false
        }
    }
}
