package com.tifloacosta.nativeprototype

import java.net.URI

/** Pure HTTP response policy, for a URL pinned in a reviewed bundled manifest.
 * No I/O or authorization: callers must never pass research-catalog URLs here.
 */
internal object ReaderNeuralTransferPolicy {
    data class Resume(val offset: Long, val etag: String)
    data class Accepted(val remaining: Long, val strongETag: String?)
    private val etagPattern = Regex("\"[!#-~]+\"")
    fun strongETag(value: String?): String? = value?.takeIf { etagPattern.matches(it) }
    fun validSource(source: String): Boolean = try {
        val u = URI(source)
        u.scheme == "https" && !u.host.isNullOrEmpty() && u.userInfo == null &&
            u.port == -1 && u.rawQuery == null && u.rawFragment == null &&
            !u.rawPath.isNullOrBlank() && u.rawPath != "/" && u.normalize() == u &&
            (u.rawPath.matches(Regex("/[A-Za-z0-9_/-]+(?:\\.[A-Za-z0-9_-]+)*")) ||
                source == ReaderNeuralMagpieRange.CODEC_SOURCE) &&
            !u.rawPath.contains("//")
    } catch (_: Exception) { false }

    fun accept(total: Long, resume: Resume?, status: Int, length: Long?,
               range: String?, etag: String?, encoding: String?): Accepted? {
        if (total <= 0 || (encoding != null && !encoding.equals("identity", true))) return null
        val tag = strongETag(etag)
        if (resume == null) {
            if (status != 200 || range != null || (length != null && length != total)) return null
            return Accepted(total, tag)
        }
        if (resume.offset <= 0 || resume.offset >= total || strongETag(resume.etag) == null ||
            tag != resume.etag || status != 206) return null
        val remaining = total - resume.offset
        if (range != "bytes ${resume.offset}-${total - 1}/$total" ||
            (length != null && length != remaining)) return null
        return Accepted(remaining, tag)
    }
}

/** Exact data slices of the immutable NVIDIA archive used by iOS 1.8.
 * Independently reconciled with Android preparation's ten member pins.
 * No general-purpose TAR download, extraction, license or voice approval. */
internal object ReaderNeuralMagpieRange {
    const val SOURCE = "https://huggingface.co/nvidia/magpie_tts_multilingual_357m/resolve/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/magpie_tts_multilingual_357m.nemo"
    const val CODEC_SOURCE = "https://huggingface.co/nvidia/nemo-nano-codec-22khz-1.89kbps-21.5fps/resolve/fc00890b604aa2de298d2641ffc6c5f6caf8c4d7/nemo_nano_codec_22khz_1.89kbps_21.5fps.decoder.f16.gguf"
    const val ARCHIVE_BYTES = 1470208000L
    data class Member(val start:Long,val end:Long,val sha:String) {
        val bytes:Long get()=end-start+1
    }
    private val members = mapOf(
        "05adc40366e149b69319acd4b28a4919_pt_br_prondict-v1.0.dict" to Member(3072L,3583355L,"6492abc404db16bbad83dd9d7f9a60eb617699f0a3ff54b3be6184e14507b745"),
        "41913ebaa70342058574da74293b7630_magpie_tts_multilingual_357m.nemo.speakers.json" to Member(10907136L,10907203L,"36cdcf01ebc0afb506660ac71f2d0a211236374ad5c872d7d8d985a3f9f6ccaf"),
        "61d57a4ccb064d1e8e3d9f871c571932_heteronyms-052722" to Member(10909184L,10910789L,"b701909aedf753172eff223950f8859cd4b9b4c80199cf0a6e9ac4a307c8f8ec"),
        "74b3e832fe914a569fcd42b51d06b2f1_ipa_dict_nv23.05.txt" to Member(10912768L,10918186L,"252e8eaf60dfd891520759913dc8534393eebfa8d57192365f76f9229f294e9e"),
        "7dbc31751f224f2486090d59dc95b9f7_es_ES_nv230301.dict" to Member(10919936L,13150845L,"94c9a25bb359f733cd863c887d0112e7ae19a744b0333ef64b6a88e576428669"),
        "c5e4ec2af5a14ce294f4b9edcc936535_de_nv230119.heteronym" to Member(13152768L,13197333L,"771cc585a574fd35bd14f4ce6108edf1e0e512a8dbc810db7de4c1165ba9d0ef"),
        "cf01ab5c48c84f3282ef7888263361e5_de_nv230119.dict" to Member(13199360L,17513266L,"5c7bbf3346ebd6dc57769b5cc805124215cb1bcc3b8174c4254e9e928c5d6094"),
        "dc7d60d6b15a4651b21c9ca2932b62c6_ipa_cmudict-0.7b_nv23.01.txt" to Member(1459781120L,1462874216L,"7ea5c4c2c59cc780748b24d4ab60bd689779c4ac4ea7e27c0a8c3e20f300c0fa"),
        "339da71c54b046f98cbcf38ef6d4ff67_hindi_phoneme_merged_phoneme_dict.dict" to Member(1462876160L,1470196023L,"3b50cc2c21cd8d34983d8492c91308e9db4a58c1194d6506fdbb2b97aead75fc"),
        "model_config.yaml" to Member(1470197760L,1470206117L,"9577bfa4769981849feccd6a54d38425d81fff41ac16c282f60be97faf46ebe4"))
    fun isMemberName(name:String):Boolean = name in members
    fun member(source:String,name:String,bytes:Long,sha:String):Member? =
        if(source==SOURCE) members[name]?.takeIf{it.bytes==bytes && it.sha==sha} else null
    fun validPin(source:String,name:String,bytes:Long,sha:String):Boolean =
        if(source==SOURCE || isMemberName(name)) member(source,name,bytes,sha)!=null else true
    fun accept(member:Member,resume:ReaderNeuralTransferPolicy.Resume?,status:Int,
               length:Long?,range:String?,etag:String?,encoding:String?):ReaderNeuralTransferPolicy.Accepted? {
        val offset=resume?.offset?:0L
        if(member.start<0 || member.end<member.start || member.end>=ARCHIVE_BYTES ||
            offset<0 || offset>=member.bytes || status!=206 ||
            (encoding!=null && !encoding.equals("identity",true)) ||
            range!="bytes ${member.start+offset}-${member.end}/$ARCHIVE_BYTES" ||
            (length!=null && length!=member.bytes-offset))return null
        val tag=ReaderNeuralTransferPolicy.strongETag(etag)
        if(resume!=null && (offset<=0 || tag==null || tag!=resume.etag))return null
        return ReaderNeuralTransferPolicy.Accepted(member.bytes-offset,tag)
    }
}
