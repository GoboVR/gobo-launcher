package org.gobovr.openhome.data

/** Tiny storage boundary so repository tests can run on the JVM without Android. */
interface KeyValueStorage {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
}

class InMemoryStorage(initial: Map<String, String> = emptyMap()) : KeyValueStorage {
    private val values = HashMap(initial)

    override fun getString(key: String): String? = values[key]

    override fun putString(key: String, value: String) {
        values[key] = value
    }
}
