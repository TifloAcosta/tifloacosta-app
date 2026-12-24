package com.tifloacosta.nativeprototype

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import java.util.zip.ZipFile
import org.json.JSONObject

/** Isolated diagnostic only. The production selector must not load this candidate. */
internal object ReaderNeuralKittenNative {
    init { System.loadLibrary("tiflo_neural_g2p") }
    external fun openNative(path: String): Long
    external fun renderNative(handle: Long, ids: LongArray, style: FloatArray): FloatArray
    external fun closeNative(handle: Long)
}

internal object ReaderNeuralKittenAssets {
    val hashes = linkedMapOf(
        "elena" to "cf8dd81492f8abee15d207743aaa23d2ee5d4c825ebeed03ac264bedf32fea95",
        "mateo" to "fce203963fa919e87e22c390ce5832f9527fee1d9140c7b9464947b36e175780",
        "pablo" to "4252607dda288d7ab8c23b5c072319a36bea43a264a2348dbb289cb969409dec",
        "sofia" to "2af5752abe38204daf89718cfdc2de2c9a03a3e31511b79104e54f1b0be67ff4"
    )
    private const val KITTEN="https://huggingface.co/KittenML/kitten-tts-2-pico/resolve/a5632deac7d92f6178db814d933eba746a97f2dc/"
    private const val G2P="https://huggingface.co/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/"
    data class FilePin(val name:String,val bytes:Long,val sha256:String,val source:String)
    val files=listOf(
        FilePin("model.onnx",3967605L,"53b72529e05b3bd92c754185cada01b9414947a6795a24540d792dcf2b7ad92c",KITTEN+"kitten_tts_2_pico_es_int4.onnx"),
        FilePin("voices.npz",2089950L,"832e908c27bc7f8e63dbd96e2a9b15c8e45c7c67b9fe2aff27435887ea2e7c07",KITTEN+"voices_es.npz"),
        FilePin("vocab.json",1313L,"f96ba7baac25095152c28d9d23bca33685cd7411aad802f9fb1c9a3d2b06d046",KITTEN+"vocab.json"),
        FilePin("g2p_encoder_int8.onnx",7442863L,"096c71ce8373bd6d4c364b9fb2b20d8bad069fe3377e8753bd0fe15547d4be7d",G2P+"onnx/g2p_encoder_int8.onnx"),
        FilePin("g2p_decoder_int8.onnx",8760593L,"c49ed6acd4df71eb97cd9c85c91bdb9eb8b2dfbc603c3ce76773e8177b089b1f",G2P+"onnx/g2p_decoder_int8.onnx"),
        FilePin("g2p_tokenizer.json",56791L,"c91cf2b63537edbcd03a45bb27dc5be86ca8f870b972870e791655d9d947f124",G2P+"g2p_tokenizer.json")
    )
    private val pins=files.associate{it.name to (it.bytes to it.sha256)}
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 255) }
    fun verify(root: File) {
        check(root.list()?.toSet() == pins.keys)
        for ((name, pin) in pins) {
            val file = File(root, name)
            check(java.nio.file.Files.isRegularFile(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
            check(file.length() == pin.first)
            val h = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(65536)
                var total = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    check(total <= pin.first)
                    h.update(buffer, 0, n)
                }
                check(total == pin.first)
            }
            check(hex(h.digest()) == pin.second) { "Kitten asset pin mismatch: $name" }
        }
    }
    fun matrix(root: File, name: String): FloatArray {
        val expected = hashes.getValue(name)
        val count = 510 * 256 * 4
        val data = ZipFile(File(root, "voices.npz")).use { archive ->
            val entries = archive.entries().asSequence().toList()
            check(entries.size == hashes.size && entries.map { it.name }.toSet() == hashes.keys.map { "$it.npy" }.toSet())
            val item = entries.single { it.name == "$name.npy" }
            check(!item.isDirectory && item.size in 10L..(count + 4096L))
            val bytes = ByteArray(item.size.toInt())
            archive.getInputStream(item).use { input ->
                java.io.DataInputStream(input).readFully(bytes)
                check(input.read() == -1)
            }
            bytes
        }
        check(data.copyOfRange(0, 8).contentEquals(byteArrayOf(0x93.toByte(), 0x4e, 0x55, 0x4d, 0x50, 0x59, 1, 0)))
        val offset = 10 + (data[8].toInt() and 255) + ((data[9].toInt() and 255) shl 8)
        check(data.size - offset == count)
        val payload = data.copyOfRange(offset, data.size)
        check(hex(MessageDigest.getInstance("SHA-256").digest(payload)) == expected)
        val floats = FloatArray(510 * 256)
        ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(floats)
        check(floats.all { it.isFinite() })
        return floats
    }
}

internal object ReaderNeuralKittenInput {
    data class Tensors(val ids: LongArray, val style: FloatArray)
    fun tensors(ipa: String, vocabulary: Map<String, Long>, matrix: FloatArray): Tensors {
        val points = Normalizer.normalize(ipa, Normalizer.Form.NFC).codePoints().toArray()
        check(points.size in 1..350 && matrix.size == 510 * 256)
        val ids = LongArray(points.size + 2)
        for ((i, cp) in points.withIndex()) {
            ids[i + 1] = vocabulary.getValue(String(Character.toChars(cp))).also { check(it >= 0) }
        }
        val offset = points.size * 256
        val style = matrix.copyOfRange(offset, offset + 256)
        check(style.all { it.isFinite() })
        return Tensors(ids, style)
    }
}

internal class ReaderNeuralKittenEngine private constructor(private val root:File,deferred:Boolean):AutoCloseable {
    constructor(root:File):this(root,false)
    sealed class Open {
        data class Ready(val engine:ReaderNeuralKittenEngine):Open()
        data class CleanFailure(val error:Throwable):Open()
        data class PartialFailure(val engine:ReaderNeuralKittenEngine,val error:Throwable):Open()
    }
    companion object {
        fun openRecoverable(root:File):Open {
            val owner=ReaderNeuralKittenEngine(root,true)
            return try { owner.initialize();Open.Ready(owner) }
            catch(error:Throwable) {
                try { owner.close();Open.CleanFailure(error) }
                catch(cleanup:Throwable) {
                    if(cleanup!==error)error.addSuppressed(cleanup)
                    Open.PartialFailure(owner,error)
                }
            }
        }
    }
    private var frontend = 0L
    private var model = 0L
    private lateinit var vocab: Map<String, Long>
    private lateinit var src: JSONObject
    private lateinit var dst: Map<Long, String>
    init {
        // Preserve the historic diagnostic constructor. The lease-aware caller
        // uses openRecoverable so partial handles cannot escape the owner.
        if(!deferred) {
            try { initialize() }
            catch(error:Throwable) {
                try { close() }
                catch(cleanup:Throwable) { if(cleanup!==error)error.addSuppressed(cleanup) }
                throw error
            }
        }
    }
    private fun initialize() {
        ReaderNeuralKittenAssets.verify(root)
        val v = JSONObject(File(root, "vocab.json").readText())
        vocab = v.keys().asSequence().associateWith { v.getLong(it) }
        val tok = JSONObject(File(root, "g2p_tokenizer.json").readText())
        src = tok.getJSONObject("src_vocab")
        val target = tok.getJSONObject("tgt_vocab")
        dst = target.keys().asSequence().associate { target.getLong(it) to it }
        frontend = ReaderNeuralNativeG2P.openNative(root.path)
        check(frontend != 0L)
        model = ReaderNeuralKittenNative.openNative(File(root, "model.onnx").path)
        check(model != 0L)
    }
    private fun phonemes(word: String): String {
        val ids = mutableListOf(src.getLong("<es>"))
        Normalizer.normalize(word.lowercase(Locale.ROOT), Normalizer.Form.NFC).codePoints().forEach { cp ->
            val ch = String(Character.toChars(cp))
            if (src.has(ch)) ids.add(src.getLong(ch))
            else ch.toByteArray(Charsets.UTF_8).forEach { b ->
                ids.add(src.getLong("<byte_%02x>".format(Locale.ROOT, b.toInt() and 255)))
            }
        }
        ids.add(2)
        return ReaderNeuralNativeG2P.inferNative(frontend, ids.toLongArray()).joinToString("") { dst.getValue(it) }.also { check(it.isNotBlank()) }
    }
    private fun typography(text: String): String = buildString {
        for ((i, c) in text.withIndex()) append(when (c) {
            '«', '»', '‹', '›' -> " comillas "
            '[' -> " abre corchete "
            ']' -> " cierra corchete "
            '\'', '’', '‘' -> if (i > 0 && i < text.lastIndex && text[i-1].isLetter() && text[i+1].isLetter()) " " else " comillas "
            else -> c.toString()
        })
    }.replace(Regex("\\s+"), " ").trim()
    fun render(name: String, text: String, cancelled: () -> Boolean): FloatArray {
        check(!cancelled() && model != 0L && frontend != 0L)
        val prepared = typography(ReaderNeuralSpanishText.prepare(text))
        val pieces = Regex("[\\p{L}\\p{M}]+|[.,!?;:]|\\s+").findAll(prepared).map { it.value }.toList()
        check(pieces.joinToString("") == prepared)
        var ipa = pieces.joinToString("") { p ->
            check(!cancelled())
            if (p.codePoints().anyMatch { Character.isLetter(it) }) phonemes(p) else if (p.isBlank()) " " else p
        }
        for ((seq, symbol) in listOf("t͡ʃ" to "ʧ", "tʃ" to "ʧ", "d͡ʒ" to "ʤ", "dʒ" to "ʤ")) {
            if (vocab.containsKey(symbol)) ipa = ipa.replace(seq, symbol)
        }
        val tensors = ReaderNeuralKittenInput.tensors(ipa, vocab, ReaderNeuralKittenAssets.matrix(root, name))
        check(!cancelled())
        val audio = ReaderNeuralKittenNative.renderNative(model, tensors.ids, tensors.style)
        check(!cancelled() && audio.size in 1..720000 && audio.all { it.isFinite() })
        val peak = audio.maxOf { kotlin.math.abs(it) }
        if (peak > 1f) for (i in audio.indices) audio[i] /= peak
        return audio
    }
    override fun close() {
        if (model != 0L) { ReaderNeuralKittenNative.closeNative(model); model = 0 }
        if (frontend != 0L) { ReaderNeuralNativeG2P.closeNative(frontend); frontend = 0 }
    }
}
