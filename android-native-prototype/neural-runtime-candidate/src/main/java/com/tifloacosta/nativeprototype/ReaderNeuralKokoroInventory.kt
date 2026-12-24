package com.tifloacosta.nativeprototype

/** Exact speaker indices of the pinned Sherpa Kokoro INT8 v1.0 bundle,
 * matched to the iOS 1.8 inventory and Android research catalog.
 * Diagnostic only. Neither an approval manifest nor an authorization. */
internal object ReaderNeuralKokoroInventory {
    data class Entry(val voice:String,val sid:Int,val locale:String)
    val entries=listOf(
        Entry("kokoro:af_alloy",0,"en-US"),
        Entry("kokoro:af_aoede",1,"en-US"),
        Entry("kokoro:af_bella",2,"en-US"),
        Entry("kokoro:af_heart",3,"en-US"),
        Entry("kokoro:af_jessica",4,"en-US"),
        Entry("kokoro:af_kore",5,"en-US"),
        Entry("kokoro:af_nicole",6,"en-US"),
        Entry("kokoro:af_nova",7,"en-US"),
        Entry("kokoro:af_river",8,"en-US"),
        Entry("kokoro:af_sarah",9,"en-US"),
        Entry("kokoro:af_sky",10,"en-US"),
        Entry("kokoro:am_adam",11,"en-US"),
        Entry("kokoro:am_echo",12,"en-US"),
        Entry("kokoro:am_eric",13,"en-US"),
        Entry("kokoro:am_fenrir",14,"en-US"),
        Entry("kokoro:am_liam",15,"en-US"),
        Entry("kokoro:am_michael",16,"en-US"),
        Entry("kokoro:am_onyx",17,"en-US"),
        Entry("kokoro:am_puck",18,"en-US"),
        Entry("kokoro:am_santa",19,"en-US"),
        Entry("kokoro:bf_alice",20,"en-GB"),
        Entry("kokoro:bf_emma",21,"en-GB"),
        Entry("kokoro:bf_isabella",22,"en-GB"),
        Entry("kokoro:bf_lily",23,"en-GB"),
        Entry("kokoro:bm_daniel",24,"en-GB"),
        Entry("kokoro:bm_fable",25,"en-GB"),
        Entry("kokoro:bm_george",26,"en-GB"),
        Entry("kokoro:bm_lewis",27,"en-GB"),
        Entry("kokoro:ef_dora",28,"es"),
        Entry("kokoro:em_alex",29,"es"),
        Entry("kokoro:ff_siwis",30,"fr"),
        Entry("kokoro:hf_alpha",31,"hi"),
        Entry("kokoro:hf_beta",32,"hi"),
        Entry("kokoro:hm_omega",33,"hi"),
        Entry("kokoro:hm_psi",34,"hi"),
        Entry("kokoro:if_sara",35,"it"),
        Entry("kokoro:im_nicola",36,"it"),
        Entry("kokoro:jf_alpha",37,"ja"),
        Entry("kokoro:jf_gongitsune",38,"ja"),
        Entry("kokoro:jf_nezumi",39,"ja"),
        Entry("kokoro:jf_tebukuro",40,"ja"),
        Entry("kokoro:jm_kumo",41,"ja"),
        Entry("kokoro:pf_dora",42,"pt-BR"),
        Entry("kokoro:pm_alex",43,"pt-BR"),
        Entry("kokoro:pm_santa",44,"pt-BR"),
        Entry("kokoro:zf_xiaobei",45,"zh-CN"),
        Entry("kokoro:zf_xiaoni",46,"zh-CN"),
        Entry("kokoro:zf_xiaoxiao",47,"zh-CN"),
        Entry("kokoro:zf_xiaoyi",48,"zh-CN"),
        Entry("kokoro:zm_yunjian",49,"zh-CN"),
        Entry("kokoro:zm_yunxi",50,"zh-CN"),
        Entry("kokoro:zm_yunxia",51,"zh-CN"),
        Entry("kokoro:zm_yunyang",52,"zh-CN"),
        Entry("kokoro:em_santa",53,"es"))
    // Preserve immutable speaker indices. The 1.8 scope defers Hindi;
    // no change to the original research catalog or production registry.
    val releaseEntries=entries.filterNot { it.sid in 31..34 }
    fun neuralLanguage(sid:Int):String? = when(releaseEntries.firstOrNull { it.sid==sid }?.locale) {
        "en-US","en-GB" -> "en"
        "es" -> "es"
        "fr" -> "fr"
        // Italian, Portuguese, Japanese and Chinese require separately
        // validated frontends. Do not silently substitute English.
        else -> null
    }
    val neuralDiagnosticEntries=releaseEntries.filter { neuralLanguage(it.sid)!=null }
    fun latinLanguage(sid:Int):String? = releaseEntries.firstOrNull { it.sid==sid }?.locale?.takeIf { it=="it" || it=="pt-BR" }
    val latinDiagnosticEntries=releaseEntries.filter { latinLanguage(it.sid)!=null }
    fun chineseLanguage(sid:Int):String? = releaseEntries.firstOrNull { it.sid==sid }?.locale?.takeIf { it=="zh-CN" }
    val chineseDiagnosticEntries=releaseEntries.filter { chineseLanguage(it.sid)!=null }
    fun japaneseLanguage(sid:Int):String? = releaseEntries.firstOrNull { it.sid==sid }?.locale?.takeIf { it=="ja" }
    val japaneseDiagnosticEntries=releaseEntries.filter { japaneseLanguage(it.sid)!=null }
}
