package com.tifloacosta.nativeprototype

import java.text.BreakIterator
import java.text.Normalizer
import java.util.Locale

/**
 * Isolated Android port of the Portuguese/Italian rules and E2M mapping in
 * ios-app-native/NeuralDiagnostics/KokoroPinnedFrontend/LatinPhonemizer.swift
 * at f4405421f7b9511355ffd79d954c7206fe6bf593.
 * Same diagnostic rules, not a guarantee of contextual pronunciation.
 * Unlike a permissive fallback, unknown graphemes are rejected explicitly.
 * Keep the original upstream notices and independent distribution review.
 */
internal object ReaderNeuralKokoroLatinFrontend {
    private val portuguese=mapOf(
        "ção" to "saːw̃",
        "ções" to "sõːjs",
        "nh" to "ɲ",
        "lh" to "ʎ",
        "ch" to "ʃ",
        "qu" to "k",
        "gu" to "ɡ",
        "rr" to "ʁː",
        "ss" to "s",
        "sc" to "s",
        "ão" to "aːw̃",
        "ãe" to "aːj̃",
        "õe" to "oːj̃",
        "á" to "aː",
        "â" to "ɐː",
        "ã" to "ɐ̃ː",
        "é" to "ɛː",
        "ê" to "eː",
        "í" to "iː",
        "ó" to "ɔː",
        "ô" to "oː",
        "õ" to "õː",
        "ú" to "uː",
        "ç" to "s",
        "ou" to "oː",
        "ei" to "eːj",
        "ai" to "aːj",
        "oi" to "oːj",
        "a" to "a",
        "b" to "b",
        "c" to "k",
        "d" to "d",
        "e" to "e",
        "f" to "f",
        "g" to "ɡ",
        "h" to "",
        "i" to "i",
        "j" to "ʒ",
        "k" to "k",
        "l" to "l",
        "m" to "m",
        "n" to "n",
        "o" to "o",
        "p" to "p",
        "r" to "ɾ",
        "s" to "s",
        "t" to "t",
        "u" to "u",
        "v" to "v",
        "w" to "w",
        "x" to "ʃ",
        "y" to "i",
        "z" to "z")
    private val italian=mapOf(
        "gli" to "ʎi",
        "sce" to "ʃe",
        "sci" to "ʃi",
        "ghi" to "ɡi",
        "ghe" to "ɡe",
        "chi" to "ki",
        "che" to "ke",
        "gn" to "ɲ",
        "gl" to "ʎ",
        "sc" to "sk",
        "gh" to "ɡ",
        "ch" to "k",
        "qu" to "kw",
        "ci" to "tʃi",
        "ce" to "tʃe",
        "gi" to "dʒi",
        "ge" to "dʒe",
        "zz" to "tːs",
        "ss" to "sː",
        "rr" to "rː",
        "ll" to "lː",
        "nn" to "nː",
        "mm" to "mː",
        "pp" to "pː",
        "tt" to "tː",
        "cc" to "kː",
        "ff" to "fː",
        "bb" to "bː",
        "dd" to "dː",
        "gg" to "ɡː",
        "à" to "a",
        "è" to "ɛ",
        "é" to "e",
        "ì" to "i",
        "ò" to "ɔ",
        "ó" to "o",
        "ù" to "u",
        "a" to "a",
        "b" to "b",
        "c" to "k",
        "d" to "d",
        "e" to "e",
        "f" to "f",
        "g" to "ɡ",
        "h" to "",
        "i" to "i",
        "j" to "j",
        "k" to "k",
        "l" to "l",
        "m" to "m",
        "n" to "n",
        "o" to "o",
        "p" to "p",
        "r" to "r",
        "s" to "s",
        "t" to "t",
        "u" to "u",
        "v" to "v",
        "w" to "w",
        "x" to "ks",
        "y" to "i",
        "z" to "ts")
    private val e2m=listOf(
        "dʒ" to "ʤ",
        "tʃ" to "ʧ",
        "dz" to "ʣ",
        "ʁ" to "ɹ",
        "ɐ" to "ə")

    private fun graphemes(text:String):Int {
        val it=BreakIterator.getCharacterInstance(Locale.ROOT)
        it.setText(text)
        var count=0
        it.first()
        while(it.next()!=BreakIterator.DONE) count++
        return count
    }

    private fun word(value:String,language:String,cancelled:()->Boolean):String {
        val text=Normalizer.normalize(value.lowercase(Locale.ROOT),Normalizer.Form.NFC)
        val rules=when(language) {"pt-BR"->portuguese;"it"->italian;else->error("Unsupported diagnostic locale")}
        val maxLength=if(language=="pt-BR")4 else 3
        val out=StringBuilder()
        var i=0
        while(i<text.length) {
            check(!cancelled())
            if(language=="pt-BR" && i+1<text.length && text[i]=='c' && text[i+1] in "eiéí") {
                out.append("s");i++;continue
            }
            val key=(minOf(maxLength,text.length-i) downTo 1).firstNotNullOfOrNull { n ->
                text.substring(i,i+n).takeIf(rules::containsKey)
            } ?: error("Unsupported grapheme in Latin frontend")
            out.append(rules.getValue(key))
            i+=key.length
        }
        var result=out.toString()
        for((from,to) in e2m) result=result.replace(from,to)
        check(result.isNotBlank())
        return if(graphemes(result)>=4)"ˈ"+result else result
    }

    fun phonemes(input:String,language:String,cancelled:()->Boolean):String {
        check(language in setOf("it","pt-BR") && input.length in 1..120 && !cancelled())
        val text=Normalizer.normalize(input,Normalizer.Form.NFC)
            .replace('’','\'').trim()
        val pieces=Regex("[\\p{L}\\p{M}]+|[.,!?;:']|\\s+").findAll(text).map{it.value}.toList()
        check(pieces.joinToString("")==text)
        val result=pieces.joinToString(""){piece->
            check(!cancelled())
            if(piece.codePoints().anyMatch{Character.isLetter(it)}) word(piece,language,cancelled)
            else if(piece.isBlank()) " " else piece
        }
        check(result.isNotBlank() && !cancelled())
        return result
    }
}
