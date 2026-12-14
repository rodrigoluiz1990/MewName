package com.mewname.app.domain

import android.content.Context
import org.json.JSONObject

/**
 * Trainer acronyms for individual special backgrounds, keyed by the bundled asset path under
 * [SpecialBackgroundCatalog.PATH], whose folder gives the category. A background without its own
 * acronym keeps the category symbol from the name preset.
 *
 * Learned and calibration references carry no background identity; choosing a background in the
 * review links that reference to it, so later reads of the same card resolve to it as well.
 */
internal object BackgroundAcronymStore {
    const val PREFS = "background_acronyms"
    private const val ACRONYMS = "acronyms"
    private const val LINKS = "links"
    const val MAX_LENGTH = 6

    fun acronyms(context: Context): Map<String, String> = read(context, ACRONYMS)

    fun acronym(context: Context, file: String?): String? = file?.let { acronyms(context)[it] }

    /** A blank value, or the category default, removes the custom acronym. */
    fun setAcronym(context: Context, file: String, acronym: String?, default: String?) {
        val value = acronym?.trim()?.take(MAX_LENGTH).orEmpty()
        write(context, ACRONYMS) { if (value.isEmpty() || value == default) remove(file) else put(file, value) }
    }

    fun link(context: Context, referenceName: String?, file: String) {
        if (referenceName.isNullOrBlank() || bundledFile(referenceName) != null) return
        write(context, LINKS) { put(referenceName, file) }
    }

    /** Collection background for a matched reference: bundled cards directly, learned references by link. */
    fun backgroundFor(context: Context, referenceName: String?): String? {
        if (referenceName.isNullOrBlank()) return null
        return bundledFile(referenceName) ?: read(context, LINKS)[referenceName]
    }

    /** The background behind a detected [type], with its acronym; a reference of another category is ignored. */
    fun identify(context: Context, referenceName: String?, type: com.mewname.app.model.SpecialBackgroundType?): Pair<String, String?>? {
        val file = backgroundFor(context, referenceName) ?: return null
        if (SpecialBackgroundCatalog.type(file) != (type ?: com.mewname.app.model.SpecialBackgroundType.SPECIAL)) return null
        return file to acronym(context, file)
    }

    private fun bundledFile(referenceName: String): String? =
        referenceName.takeIf { it.startsWith("${SpecialBackgroundCatalog.PATH}/") && it.endsWith(".png", true) }

    private fun read(context: Context, key: String): Map<String, String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, null) ?: return emptyMap()
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        return json.keys().asSequence().associateWith { json.optString(it) }.filterValues { it.isNotBlank() }
    }

    private fun write(context: Context, key: String, change: MutableMap<String, String>.() -> Unit) {
        val values = read(context, key).toMutableMap().apply(change)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(key, JSONObject(values as Map<*, *>).toString()).apply()
    }
}
