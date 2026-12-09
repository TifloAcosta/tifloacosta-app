package com.tifloacosta.nativeprototype

/** Pure plan for reuse of exact, previously verified model packages.
 * IDs are SHA-256 digests of canonical package manifests, not engine names.
 * No disk operations or approval: caller supplies approved manifests, verified
 * installed packages, selected voices and leases from the serialized coordinator.
 */
internal object ReaderNeuralPackagePlanner {
    data class Package(val id: String, val bytes: Long)
    data class Voice(val id: String, val packages: List<String>)
    data class Plan(val download: Set<String>, val reuse: Set<String>,
                    val additionalBytes: Long, val removable: Set<String>)
    private val digest = Regex("[a-f0-9]{64}")

    fun plan(packages: List<Package>, voices: List<Voice>, selected: Set<String>,
             verifiedInstalled: Set<String>, leased: Set<String>, pending: Set<String>): Plan? {
        val byId = packages.associateBy { it.id }
        val byVoice = voices.associateBy { it.id }
        if (byId.size != packages.size || byVoice.size != voices.size ||
            packages.any { !digest.matches(it.id) || it.bytes <= 0 } ||
            voices.any { it.id.isBlank() || it.packages.isEmpty() ||
                it.packages.toSet().size != it.packages.size || it.packages.any { id -> id !in byId } } ||
            selected.any { it !in byVoice } ||
            (verifiedInstalled + leased + pending).any { it !in byId }) return null
        val required = selected.flatMap { byVoice.getValue(it).packages }.toSet()
        val download = required - verifiedInstalled
        var bytes = 0L
        for (id in download) {
            val size = byId.getValue(id).bytes
            if (size > Long.MAX_VALUE - bytes) return null
            bytes += size
        }
        // A pending operation or an active reader must keep the package even
        // when the user has deselected all of its voices.
        val removable = verifiedInstalled - (required + leased + pending)
        return Plan(download, required.intersect(verifiedInstalled), bytes, removable)
    }
}
