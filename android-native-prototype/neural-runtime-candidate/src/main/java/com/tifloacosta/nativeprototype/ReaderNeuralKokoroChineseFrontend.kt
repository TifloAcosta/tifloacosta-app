package com.tifloacosta.nativeprototype

import android.os.Build
import java.text.Normalizer
import java.util.Locale

/** Diagnostic Android Mandarin conversion. IPA inventory follows the pinned
 * iOS 1.8 ChinesePhonemizer.swift, including its attribution to
 * stefantaubert/pinyin-to-ipa (MIT); keep the original notices for review.
 * Android uses the platform ICU Han-Latin route (API 29+), not Apple's API.
 * No raw pinyin fallback, silent skipping or production registration. */
internal object ReaderNeuralKokoroChineseFrontend {
    private val initials=listOf(
        "zh" to "ʈʂ",
        "ch" to "ʈʂʰ",
        "sh" to "ʂ",
        "b" to "p",
        "p" to "pʰ",
        "m" to "m",
        "f" to "f",
        "d" to "t",
        "t" to "tʰ",
        "n" to "n",
        "l" to "l",
        "g" to "k",
        "k" to "kʰ",
        "h" to "x",
        "j" to "tɕ",
        "q" to "tɕʰ",
        "x" to "ɕ",
        "z" to "ts",
        "c" to "tsʰ",
        "s" to "s",
        "r" to "ɻ")
    private val finals=mapOf(
        "iang" to "ja0ŋ",
        "iong" to "jʊ0ŋ",
        "uang" to "wa0ŋ",
        "ueng" to "wə0ŋ",
        "iao" to "jau0",
        "ian" to "jɛ0n",
        "iou" to "jou0",
        "uai" to "wai0",
        "uan" to "wa0n",
        "uei" to "wei0",
        "uen" to "wə0n",
        "üan" to "ɥɛ0n",
        "üe" to "ɥe0",
        "ang" to "a0ŋ",
        "eng" to "ə0ŋ",
        "ing" to "i0ŋ",
        "ong" to "ʊ0ŋ",
        "ai" to "ai0",
        "ei" to "ei0",
        "ao" to "au0",
        "ou" to "ou0",
        "an" to "a0n",
        "en" to "ə0n",
        "in" to "i0n",
        "ün" to "y0n",
        "ia" to "ja0",
        "ie" to "je0",
        "uo" to "wo0",
        "ua" to "wa0",
        "a" to "a0",
        "e" to "ɤ0",
        "i" to "i0",
        "o" to "wo0",
        "u" to "u0",
        "ü" to "y0")
    private val special=mapOf("er" to "ɚ0","io" to "jɔ0","ê" to "ɛ0",
        "hng" to "hŋ0","hm" to "hm0","ng" to "ŋ0","m" to "m0","n" to "n0")
    private val toneMarks=listOf("āēīōūǖ","áéíóúǘ","ǎěǐǒǔǚ","àèìòùǜ")
    private val baseVowels="aeiouü"
    private val arrows=listOf("→","↗","↓","↘","")
    private val punctuation=mapOf("，" to ",","。" to ".","！" to "!","？" to "?",
        "；" to ";","：" to ":","、" to ",","—" to "-","「" to "\"","」" to "\"",
        "『" to "\"","』" to "\"","《" to "\"","》" to "\"","【" to "\"","】" to "\"",
        "（" to "(","）" to ")")

    internal fun syllableToIPA(syllable:String):String {
        val text=Normalizer.normalize(syllable.lowercase(Locale.ROOT),Normalizer.Form.NFC)
        var tone=4
        val plain=StringBuilder()
        for(ch in text) {
            val marked=toneMarks.indexOfFirst { ch in it }
            if(marked>=0) {
                check(tone==4)
                tone=marked
                plain.append(baseVowels[toneMarks[marked].indexOf(ch)])
            } else {
                check(ch in 'a'..'z' || ch=='ü' || ch=='ê')
                plain.append(ch)
            }
        }
        var normalized=plain.toString().replace("v","ü")
        check(normalized.isNotBlank())
        fun apply(ipa:String)=ipa.replace("0",arrows[tone])
        special[normalized]?.let{return apply(it)}
        if(normalized.startsWith("y")) {
            val rest=normalized.drop(1)
            normalized=when {
                // Pinyin y is only an orthographic onset for i, in and ing.
                // Prefixing another i breaks yīn (音) and yíng (赢).
                rest.isEmpty() -> "i"
                rest in setOf("i","in","ing") -> rest
                rest=="u" || rest=="ü" -> "ü"
                rest in setOf("uan","ue","un") -> "ü"+rest.drop(1)
                else -> "i"+rest
            }
        } else if(normalized.startsWith("w")) {
            val rest=normalized.drop(1)
            normalized=if(rest=="u" || rest.isEmpty())"u" else "u"+rest
        }
        val initial=initials.firstOrNull{normalized.startsWith(it.first)}
        val initialName=initial?.first.orEmpty()
        val initialIPA=initial?.second.orEmpty()
        var remainder=normalized.drop(initialName.length)
        check(remainder.isNotBlank())
        if(initialName in setOf("j","q","x") && remainder.startsWith("u"))
            remainder="ü"+remainder.drop(1)
        remainder=when(remainder) {"iu"->"iou";"ui"->"uei";"un"->"uen";else->remainder}
        if(remainder=="i" && initialName in setOf("zh","ch","sh","r","z","c","s"))
            return initialIPA+apply("ɨ0")
        return initialIPA+apply(checkNotNull(finals[remainder]){"Unsupported Mandarin final: "+remainder})
    }

    /** Testable boundary: one Han scalar must become one pinyin syllable. */
    fun phonemes(input:String,transliterate:(String)->String,cancelled:()->Boolean):String {
        check(input.length in 1..120 && !cancelled())
        val result=StringBuilder()
        for(cp in input.codePoints().toArray()) {
            check(!cancelled())
            val ch=String(Character.toChars(cp))
            val punct=punctuation[ch] ?: ch.takeIf{it in listOf(".",",","!","?",";",":","-","\"","(",")")}
            when {
                punct!=null -> { while(result.endsWith(" "))result.deleteCharAt(result.length-1);result.append(punct) }
                Character.isWhitespace(cp) -> if(result.isNotEmpty()&&!result.endsWith(" "))result.append(" ")
                Character.UnicodeScript.of(cp)==Character.UnicodeScript.HAN -> {
                    val pinyin=transliterate(ch).trim()
                    check(pinyin.isNotEmpty()&&pinyin!=ch && pinyin.none{it.isWhitespace()})
                    if(result.isNotEmpty()&&!result.endsWith(" "))result.append(" ")
                    result.append(syllableToIPA(pinyin))
                }
                else -> error("Unsupported text in Mandarin diagnostic")
            }
        }
        return result.toString().trim().also{check(it.isNotBlank()&&!cancelled())}
    }

    fun createPlatformConverter():(String)->String {
        check(Build.VERSION.SDK_INT>=29)
        return Api29.converter()
    }
    @android.annotation.TargetApi(29)
    private object Api29 {
        fun converter():(String)->String {
            val icu=android.icu.text.Transliterator.getInstance("Han-Latin")
            return { text -> icu.transliterate(text) }
        }
    }
}
