package com.tifloacosta.nativeprototype

import androidx.annotation.RequiresApi
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

/** Persistent voice-to-immutable-package references. One serialized owner of
 * the private registry root. Callers must verify approval and installation
 * before adding references. This component never deletes a model.
 */
@RequiresApi(26)
internal object ReaderNeuralPackageRegistry {
    private const val filename = "voice-packages.json"
    private const val maxMetadata = 1024L * 1024L
    private val digest = Regex("[a-f0-9]{64}")
    private val voiceId = Regex("[A-Za-z0-9][A-Za-z0-9_.:-]{0,255}")
    data class Snapshot(val references: Map<String,Set<String>>)
    sealed class State {
        data object Missing : State()
        data object Invalid : State()
        data class Ready(val snapshot: Snapshot) : State()
    }

    private fun valid(snapshot: Snapshot): Boolean =
        snapshot.references.all { (voice,packages) ->
            voiceId.matches(voice) && packages.isNotEmpty() && packages.all { digest.matches(it) }
        }

    fun read(root: File): State = readFile(root,filename)
    fun readPending(root:File):State = readFile(root,"pending-voice.json")
    fun writePending(root:File,expected:State,snapshot:Snapshot):Boolean =
        writeFile(root,expected,snapshot,"pending-voice.json")
    private fun readFile(root: File, filename:String): State = try {
        val base = root.toPath()
        val path = base.resolve(filename)
        if (!Files.isDirectory(base,LinkOption.NOFOLLOW_LINKS)) State.Invalid
        else if (Files.notExists(path,LinkOption.NOFOLLOW_LINKS)) State.Missing
        else if (!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS) ||
            Files.size(path) !in 1..maxMetadata) State.Invalid
        else {
            val j = JSONObject(Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS).use { it.readBytes() }.toString(Charsets.UTF_8))
            if (j.getInt("schema") != 1) State.Invalid
            else {
                val rows = j.getJSONArray("voices")
                val map = linkedMapOf<String,Set<String>>()
                var duplicate = false
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    val id = row.getString("id")
                    val values = row.getJSONArray("packages")
                    val packages = (0 until values.length()).map { values.getString(it) }
                    if (packages.size != packages.toSet().size || map.containsKey(id)) duplicate = true
                    map[id] = packages.toSet()
                }
                val snapshot = Snapshot(map.toMap())
                if (duplicate || !valid(snapshot)) State.Invalid else State.Ready(snapshot)
            }
        }
    } catch (_: Exception) { State.Invalid }

    /** Caller must not replace an invalid registry with an empty one.
     * expected is an optimistic check under the same exclusive owner.
     */
    fun write(root: File, expected: State, snapshot: Snapshot): Boolean = writeFile(root,expected,snapshot,filename)
    private fun writeFile(root:File,expected:State,snapshot:Snapshot,filename:String):Boolean {
        if (expected == State.Invalid || !valid(snapshot) || readFile(root,filename) != expected) return false
        return try {
            val rows = JSONArray()
            for ((id,packages) in snapshot.references.toSortedMap()) {
                rows.put(JSONObject().put("id",id).put("packages",JSONArray(packages.sorted())))
            }
            val data = JSONObject().put("schema",1).put("voices",rows).toString().toByteArray(Charsets.UTF_8)
            if (data.size.toLong() > maxMetadata) return false
            val base = root.toPath()
            val temp = Files.createTempFile(base,".voice-packages-",".tmp")
            try {
                FileOutputStream(temp.toFile()).use { it.write(data); it.fd.sync() }
                Files.move(temp,base.resolve(filename),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
                true
            } finally { Files.deleteIfExists(temp) }
        } catch (_: Exception) { false }
    }

    /** Nil means do not delete anything, including when metadata is missing.
     * Old version references are retained even if absent from a newer catalog.
     * Leases are maintained by the same owner for actual playback/jobs.
     */
    fun removable(state: State, verifiedInstalled: Set<String>,
                  leased: Set<String>, pending: Set<String>): Set<String>? {
        val snapshot = (state as? State.Ready)?.snapshot ?: return null
        if (!valid(snapshot) || (verifiedInstalled + leased + pending).any { !digest.matches(it) }) return null
        val required = snapshot.references.values.flatten().toSet()
        return verifiedInstalled - (required + leased + pending)
    }
}
