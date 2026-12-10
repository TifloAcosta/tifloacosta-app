package com.tifloacosta.nativeprototype

/** Deterministic Spanish reading preparation. No network or silent character
 * omission; keep original cursor positions in the reader, not normalized text.
 * Numeric sequences with leading zeros or >6 digits are read digit by digit.
 * This is not a date, currency, abbreviation or semantic language classifier. */
internal object ReaderNeuralSpanishText {
    private val small=listOf("cero","uno","dos","tres","cuatro","cinco","seis","siete","ocho","nueve",
        "diez","once","doce","trece","catorce","quince","dieciséis","diecisiete","dieciocho","diecinueve",
        "veinte","veintiuno","veintidós","veintitrés","veinticuatro","veinticinco","veintiséis","veintisiete","veintiocho","veintinueve")
    private val tens=listOf("","","veinte","treinta","cuarenta","cincuenta","sesenta","setenta","ochenta","noventa")
    private val hundreds=listOf("","ciento","doscientos","trescientos","cuatrocientos","quinientos","seiscientos","setecientos","ochocientos","novecientos")
    private fun cardinal(n:Int):String=when{
        n<30->small[n]
        n<100->tens[n/10]+if(n%10==0)"" else " y "+small[n%10]
        n==100->"cien"
        n<1000->hundreds[n/100]+if(n%100==0)"" else " "+cardinal(n%100)
        else->(if(n/1000==1)"mil" else cardinal(n/1000).replace(Regex("uno$"),"un")+" mil")+
            if(n%1000==0)"" else " "+cardinal(n%1000)
    }
    private fun number(s:String):String=if(s.length>6||(s.length>1&&s[0]=='0'))
        s.map{small[it-'0']}.joinToString(" ") else cardinal(s.toInt())
    private val replacements=mapOf('¿' to "?",'¡' to "!",'…' to "...",'–' to " guion ",'—' to " guion ",
        '-' to " guion ",'/' to " barra ",'%' to " por ciento ",'€' to " euros ",'$' to " dólares ",
        '@' to " arroba ",'+' to " más ",'=' to " igual ",'&' to " y ",'°' to " grados ",
        '“' to " comillas ",'”' to " comillas ",'"' to " comillas ",'(' to " abre paréntesis ",')' to " cierra paréntesis ")
    fun prepare(text:String):String {
        require(text.length in 1..120)
        val out=StringBuilder()
        var p=0
        while(p<text.length){
            val c=text[p]
            if(c in '0'..'9'){
                val start=p
                while(p<text.length&&text[p] in '0'..'9')p++
                out.append(' ').append(number(text.substring(start,p))).append(' ')
                if(p+1<text.length&&text[p] in listOf('.',',')&&text[p+1] in '0'..'9'){
                    out.append(if(text[p]==',')" coma " else " punto ");p++
                    while(p<text.length&&text[p] in '0'..'9'){out.append(small[text[p]-'0']).append(' ');p++}
                }
            }else{
                out.append(replacements[c]?:c.toString());p++
            }
        }
        return out.toString().replace(Regex("\\s+")," ").trim().also{require(it.isNotBlank()&&it.length<=1200)}
    }
}
