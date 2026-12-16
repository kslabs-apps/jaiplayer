package com.ks.jaiplayer.settings

/**
 * The app's saved settings, as plain strings. Desktop keeps them in `java.util.prefs`, Android in
 * SharedPreferences. Values are small (one value per key), so lists are stored one key per item.
 */
interface SettingsStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)

    /**
     * Runs [block], whose writes are saved together (AST-036): a store that saves to disk does so once, after it and off the
     * caller's thread, not once per value. Reads inside [block] may not see its own writes yet on Android.
     */
    fun batch(block: () -> Unit) = block()
}

/** Writes the entries of [values] that differ from what is stored, all in one batch; nothing at all when none differs (AST-036). */
fun SettingsStore.writeChanges(values: Map<String, String?>) {
    val changed = values.filter { (key, value) -> getString(key) != value }
    if (changed.isEmpty()) return
    batch { changed.forEach { (key, value) -> putString(key, value) } }
}

/** A store in memory only, for tests and previews. */
class MemorySettingsStore : SettingsStore {
    private val values = mutableMapOf<String, String>()
    override fun getString(key: String): String? = values[key]
    override fun putString(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }

    /** Every key and value, `key=value`, for tests that check what was saved. */
    fun dump(): List<String> = values.map { (k, v) -> "$k=$v" }
}
