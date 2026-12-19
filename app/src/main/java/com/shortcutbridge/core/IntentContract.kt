package com.shortcutbridge.core

/**
 * Public, documented contract for automation apps (see README "Explicit intent interface").
 * Only saved mapping IDs are accepted; no component, intent, URI or command is ever taken from the caller.
 */
object IntentContract {
    const val PACKAGE = "com.shortcutbridge"
    const val ACTION_LAUNCH = "com.shortcutbridge.action.LAUNCH"
    const val DISPATCHER_CLASS = "com.shortcutbridge.dispatch.DispatcherActivity"
    const val EXTRA_MAPPING_ID = "mapping_id"

    /** Informational only (shown in diagnostics); never used for authorization. */
    const val EXTRA_SOURCE = "com.shortcutbridge.extra.SOURCE"
    const val SOURCE_INTENT = "intent"
    const val SOURCE_LEGACY_SHORTCUT = "legacy_shortcut"
    const val SOURCE_HOME_SHORTCUT = "home_shortcut"
    const val SOURCE_IN_APP_TEST = "in_app_test"

    const val MAX_ID_LENGTH = 64
    private val ID_PATTERN = Regex("^[a-z0-9][a-z0-9_-]{0,${MAX_ID_LENGTH - 1}}$")
    private val KNOWN_SOURCES = setOf(SOURCE_INTENT, SOURCE_LEGACY_SHORTCUT, SOURCE_HOME_SHORTCUT, SOURCE_IN_APP_TEST)

    fun isValidMappingId(id: String?): Boolean = id != null && ID_PATTERN.matches(id)

    fun normalizeSource(source: String?): String = if (source in KNOWN_SOURCES) source!! else SOURCE_INTENT
}

object MappingIds {
    private const val MAX_SLUG = 40

    /** Derives a stable, human-typeable ID such as `chatgpt-voice` from a mapping name. */
    fun slugify(name: String): String {
        val slug = name.lowercase()
            .map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }
            .joinToString("")
            .replace(Regex("-+"), "-")
            .trim('-')
            .take(MAX_SLUG)
            .trim('-')
        return slug.ifEmpty { "mapping" }
    }

    fun uniqueId(name: String, existing: Collection<String>): String {
        val base = slugify(name)
        if (base !in existing) return base
        var n = 2
        while ("$base-$n" in existing) n++
        return "$base-$n"
    }
}
