package com.tifloacosta.nativeprototype

import java.util.UUID

/** A short, fixed, original phrase in each supported locale. No document text,
 * voice preference, network request or implicit download participates. */
internal object ReaderNeuralPreviewText {
    private val samples = mapOf(
        "es" to "Esta es una muestra de voz. Que disfrutes de la lectura.",
        "en" to "This is a voice sample. Enjoy your reading.",
        "fr" to "Voici un exemple de voix. Bonne lecture.",
        "de" to "Dies ist eine Stimmprobe. Viel Freude beim Lesen.",
        "it" to "Questa è una prova della voce. Buona lettura.",
        "pt" to "Esta é uma amostra de voz. Boa leitura.",
        "ja" to "音声のサンプルです。読書をお楽しみください。",
        "zh" to "这是一段语音试听。祝您阅读愉快。",
        "ko" to "음성 미리 듣기입니다. 즐거운 독서 되세요.",
        "hi" to "यह आवाज़ का नमूना है। पढ़ने का आनंद लें।",
        "ar" to "هذه عينة من الصوت. نتمنى لك قراءة ممتعة.",
        "vi" to "Đây là mẫu giọng đọc. Chúc bạn đọc sách vui vẻ."
    )
    fun forVoice(id:String):String? =
        ReaderNeuralAndroid18Scope.localeForVoice(id)?.substringBefore('-')?.let(samples::get)
}

/** A one-shot, serialized PREVIEW lease. Never changes the selected book/default
 * voice and never calls the reader's READING, AUDIO or DAISY routes.
 * Only our own cleanup token can be retried; unrelated active sessions are left alone.
 */
internal class ReaderNeuralLocalPreview {
    data class Audio(val wav:ByteArray,val duration:Double)
    private var cleanup:UUID?=null
    fun <L:Any,H:Any> recover(owner:ReaderNeuralRuntimeOwner<L,H>):Boolean {
        val token=cleanup?:return true
        return try {
            if(owner.close(token)){cleanup=null;true}else false
        } catch(_:Exception){false}
    }
    fun <L:Any,H:Any> render(owner:ReaderNeuralRuntimeOwner<L,H>,
                            choice:ReaderNeuralReadingGate.Choice,cancelled:()->Boolean):Audio? {
        if(!recover(owner)||cancelled())return null
        val text=ReaderNeuralPreviewText.forVoice(choice.voice)?:return null
        val started=when(val value=owner.start(ReaderNeuralSelection.Stored.Neural(choice),ReaderNeuralReadingGate.Use.PREVIEW)){
            is ReaderNeuralRuntimeOwner.Start.Started->value
            is ReaderNeuralRuntimeOwner.Start.CleanupRequired->{cleanup=value.id;recover(owner);return null}
            else->return null
        }
        var audio:Audio?=null
        try {
            if(!cancelled()&&text.length<=started.limit){
                val wav=owner.render(started.id,text,cancelled)
                val clip=ReaderNeuralAudioContract.validate(wav)
                if(clip!=null&&!cancelled())audio=Audio(wav,clip.duration)
            }
        } catch(_:Exception){
            audio=null
        } finally {
            // Release before delivering any audio to the UI. If close fails,
            // retain the token and lease for a safe retry on the same worker.
            cleanup=started.id
            if(!recover(owner))audio=null
        }
        return audio?.takeUnless{cancelled()}
    }
}
