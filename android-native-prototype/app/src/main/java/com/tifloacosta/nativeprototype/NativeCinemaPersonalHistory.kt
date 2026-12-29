package com.tifloacosta.nativeprototype

import java.util.UUID

/** Resolve history references only against the local, owned personal collection. */
internal object NativeCinemaPersonalHistory {
    const val SOURCE = "personal"
    private const val PREFIX = "personal-cinema:"
    private fun validId(id: String) = runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)
    fun reference(id: String): String {
        require(validId(id))
        return PREFIX + id
    }
    fun isReference(reference: String) = reference.startsWith(PREFIX) && validId(reference.removePrefix(PREFIX))
    fun findId(key: String, ids: List<String>, hashReference: (String) -> String): String? {
        if (!key.matches(Regex("[a-f0-9]{64}"))) return null
        return ids.firstOrNull { validId(it) && hashReference(reference(it)) == key }
    }
}
