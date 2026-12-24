package com.tifloacosta.nativeprototype

import java.text.Normalizer

/** Isolated Android port of the 193 M2P entries in iOS 1.8
 * JapanesePhonemizer.swift at f4405421f7b9511355ffd79d954c7206fe6bf593.
 * A tokenizer supplies complete surface/katakana pronunciation pairs.
 * No tokenizer library is linked into the registered reader by this code.
 * Unknown characters, missing readings and lost source text fail closed. */
internal object ReaderNeuralKokoroJapaneseFrontend {
    data class Token(val surface:String,val pronunciation:String?)
    private val digraphs=mapOf(
        "イェ" to "je",
        "ウィ" to "wi",
        "ウゥ" to "wu",
        "ウェ" to "we",
        "ウォ" to "wo",
        "キィ" to "kyi",
        "キェ" to "kye",
        "キャ" to "kya",
        "キュ" to "kyu",
        "キョ" to "kyo",
        "ギィ" to "gyi",
        "ギェ" to "gye",
        "ギャ" to "gya",
        "ギュ" to "gyu",
        "ギョ" to "gyo",
        "クァ" to "kwa",
        "クィ" to "kwi",
        "クゥ" to "kwu",
        "クェ" to "kwe",
        "クォ" to "kwo",
        "クヮ" to "kwa",
        "グァ" to "gwa",
        "グィ" to "gwi",
        "グゥ" to "gwu",
        "グェ" to "gwe",
        "グォ" to "gwo",
        "グヮ" to "gwa",
        "シェ" to "she",
        "シャ" to "sha",
        "シュ" to "shu",
        "ショ" to "sho",
        "ジェ" to "je",
        "ジャ" to "ja",
        "ジュ" to "ju",
        "ジョ" to "jo",
        "スィ" to "si",
        "ズィ" to "zi",
        "チェ" to "che",
        "チャ" to "cha",
        "チュ" to "chu",
        "チョ" to "cho",
        "ヂェ" to "je",
        "ヂャ" to "ja",
        "ヂュ" to "ju",
        "ヂョ" to "jo",
        "ツァ" to "tsa",
        "ツィ" to "tsi",
        "ツェ" to "tse",
        "ツォ" to "tso",
        "ティ" to "ti",
        "テェ" to "tye",
        "テャ" to "tya",
        "テュ" to "tyu",
        "テョ" to "tyo",
        "ディ" to "di",
        "デェ" to "dye",
        "デャ" to "dya",
        "デュ" to "dyu",
        "デョ" to "dyo",
        "トゥ" to "tu",
        "ドゥ" to "du",
        "ニィ" to "nyi",
        "ニェ" to "nye",
        "ニャ" to "nya",
        "ニュ" to "nyu",
        "ニョ" to "nyo",
        "ヒィ" to "hyi",
        "ヒェ" to "hye",
        "ヒャ" to "hya",
        "ヒュ" to "hyu",
        "ヒョ" to "hyo",
        "ビィ" to "byi",
        "ビェ" to "bye",
        "ビャ" to "bya",
        "ビュ" to "byu",
        "ビョ" to "byo",
        "ピィ" to "pyi",
        "ピェ" to "pye",
        "ピャ" to "pya",
        "ピュ" to "pyu",
        "ピョ" to "pyo",
        "ファ" to "fa",
        "フィ" to "fi",
        "フェ" to "fe",
        "フォ" to "fo",
        "ミィ" to "myi",
        "ミェ" to "mye",
        "ミャ" to "mya",
        "ミュ" to "myu",
        "ミョ" to "myo",
        "リィ" to "ryi",
        "リェ" to "rye",
        "リャ" to "rya",
        "リュ" to "ryu",
        "リョ" to "ryo",
        "ヴァ" to "va",
        "ヴィ" to "vi",
        "ヴェ" to "ve",
        "ヴォ" to "vo",
        "ヴャ" to "bya",
        "ヴュ" to "byu",
        "ヴョ" to "byo")
    private val singles=mapOf(
        "ァ" to "a",
        "ア" to "a",
        "ィ" to "i",
        "イ" to "i",
        "ゥ" to "u",
        "ウ" to "u",
        "ェ" to "e",
        "エ" to "e",
        "ォ" to "o",
        "オ" to "o",
        "カ" to "ka",
        "ガ" to "ga",
        "キ" to "ki",
        "ギ" to "gi",
        "ク" to "ku",
        "グ" to "gu",
        "ケ" to "ke",
        "ゲ" to "ge",
        "コ" to "ko",
        "ゴ" to "go",
        "サ" to "sa",
        "ザ" to "za",
        "シ" to "shi",
        "ジ" to "ji",
        "ス" to "su",
        "ズ" to "zu",
        "セ" to "se",
        "ゼ" to "ze",
        "ソ" to "so",
        "ゾ" to "zo",
        "タ" to "ta",
        "ダ" to "da",
        "チ" to "chi",
        "ヂ" to "ji",
        "ツ" to "tsu",
        "ヅ" to "zu",
        "テ" to "te",
        "デ" to "de",
        "ト" to "to",
        "ド" to "do",
        "ナ" to "na",
        "ニ" to "ni",
        "ヌ" to "nu",
        "ネ" to "ne",
        "ノ" to "no",
        "ハ" to "ha",
        "バ" to "ba",
        "パ" to "pa",
        "ヒ" to "hi",
        "ビ" to "bi",
        "ピ" to "pi",
        "フ" to "fu",
        "ブ" to "bu",
        "プ" to "pu",
        "ヘ" to "he",
        "ベ" to "be",
        "ペ" to "pe",
        "ホ" to "ho",
        "ボ" to "bo",
        "ポ" to "po",
        "マ" to "ma",
        "ミ" to "mi",
        "ム" to "mu",
        "メ" to "me",
        "モ" to "mo",
        "ャ" to "ya",
        "ヤ" to "ya",
        "ュ" to "yu",
        "ユ" to "yu",
        "ョ" to "yo",
        "ヨ" to "yo",
        "ラ" to "ra",
        "リ" to "ri",
        "ル" to "ru",
        "レ" to "re",
        "ロ" to "ro",
        "ヮ" to "wa",
        "ワ" to "wa",
        "ヰ" to "i",
        "ヱ" to "e",
        "ヲ" to "o",
        "ヴ" to "vu",
        "ヵ" to "ka",
        "ヶ" to "ke",
        "ヷ" to "va",
        "ヸ" to "vi",
        "ヹ" to "ve",
        "ヺ" to "vo",
        "ッ" to "ʔ",
        "ン" to "ɴ",
        "ー" to "ː")
    private val punctuation=mapOf("「" to "\"","」" to "\"","『" to "\"","』" to "\"",
        "【" to "\"","】" to "\"","〈" to "\"","〉" to "\"","《" to "\"","》" to "\"",
        "«" to "\"","»" to "\"","、" to ",","。" to ".","！" to "!","？" to "?",
        "（" to "(","）" to ")","：" to ":","；" to ";")

    fun katakanaToPhonemes(pronunciation:String,cancelled:()->Boolean):String {
        val text=Normalizer.normalize(pronunciation,Normalizer.Form.NFKC)
        check(text.isNotBlank()&&text!="*")
        val katakana=text.map{ch->if(ch in 'ぁ'..'ゖ')(ch.code+0x60).toChar() else ch}.joinToString("")
        val out=StringBuilder()
        var i=0
        while(i<katakana.length) {
            check(!cancelled())
            val pair=katakana.substring(i,minOf(i+2,katakana.length))
            val digraph=digraphs[pair]
            if(digraph!=null) {
                out.append(digraph);i+=2
            } else {
                out.append(checkNotNull(singles[katakana[i].toString()]){"Unsupported Japanese pronunciation"})
                i++
            }
        }
        check(out.isNotBlank()&&!cancelled())
        return out.toString()
    }

    private fun punct(ch:String):String? = punctuation[ch] ?: ch.takeIf{it in listOf(".",",","!","?",";",":","-","\"","(",")")}

    fun phonemes(input:String,tokenize:(String)->List<Token>,cancelled:()->Boolean):String {
        check(input.length in 1..120&&!cancelled())
        val tokens=tokenize(input)
        check(tokens.isNotEmpty()&&tokens.all{it.surface.isNotEmpty()}&&tokens.joinToString(""){it.surface}==input)
        val out=StringBuilder()
        var lastWasWord=false
        for(token in tokens) {
            check(!cancelled())
            if(token.surface.isBlank()) {
                if(out.isNotEmpty()&&!out.endsWith(" "))out.append(" ")
                lastWasWord=false
            } else if(token.surface.all{punct(it.toString())!=null}) {
                while(out.endsWith(" "))out.deleteCharAt(out.length-1)
                token.surface.forEach{out.append(checkNotNull(punct(it.toString())))}
                lastWasWord=false
            } else {
                check(token.surface.codePoints().allMatch{cp->
                    Character.UnicodeScript.of(cp) in setOf(Character.UnicodeScript.HAN,Character.UnicodeScript.HIRAGANA,Character.UnicodeScript.KATAKANA)
                        || cp==0x30fc || cp==0x3005
                })
                val reading=checkNotNull(token.pronunciation){"Missing dictionary pronunciation"}
                if(lastWasWord)out.append(" ")
                out.append(katakanaToPhonemes(reading,cancelled))
                lastWasWord=true
            }
        }
        return out.toString().trim().also{check(it.isNotBlank()&&!cancelled())}
    }
}
