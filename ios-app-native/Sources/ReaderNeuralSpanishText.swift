import Foundation

// Deterministic Spanish reading preparation; cursor remains in original text.
// No date/currency/abbreviation inference. Unknown characters survive so the
// native frontend rejects them rather than silently dropping source content.
enum ReaderNeuralSpanishText {
    private static let small=["cero","uno","dos","tres","cuatro","cinco","seis","siete","ocho","nueve",
        "diez","once","doce","trece","catorce","quince","dieciséis","diecisiete","dieciocho","diecinueve",
        "veinte","veintiuno","veintidós","veintitrés","veinticuatro","veinticinco","veintiséis","veintisiete","veintiocho","veintinueve"]
    private static let tens=["","","veinte","treinta","cuarenta","cincuenta","sesenta","setenta","ochenta","noventa"]
    private static let hundreds=["","ciento","doscientos","trescientos","cuatrocientos","quinientos","seiscientos","setecientos","ochocientos","novecientos"]
    private static func cardinal(_ n:Int)->String {
        if n<30{return small[n]}
        if n<100{return tens[n/10]+(n%10==0 ? "" : " y "+small[n%10])}
        if n==100{return "cien"}
        if n<1000{return hundreds[n/100]+(n%100==0 ? "" : " "+cardinal(n%100))}
        let prefix=n/1000==1 ? "mil" : cardinal(n/1000).replacingOccurrences(of:"uno$",with:"un",options:.regularExpression)+" mil"
        return prefix+(n%1000==0 ? "" : " "+cardinal(n%1000))
    }
    private static func digit(_ c:Character)->Int? {
        guard c.unicodeScalars.count==1,let v=c.unicodeScalars.first?.value,v>=48,v<=57 else{return nil}
        return Int(v-48)
    }
    private static func number(_ s:[Character])->String {
        if s.count>6 || (s.count>1 && s[0]=="0"){return s.compactMap{digit($0)}.map{small[$0]}.joined(separator:" ")}
        return cardinal(Int(String(s))!)
    }
    private static let replacements:[Character:String]=["¿":"?","¡":"!","…":"...","–":" guion ","—":" guion ","-":" guion ",
        "/":" barra ","%":" por ciento ","€":" euros ","$":" dólares ","@":" arroba ","+":" más ","=":" igual ",
        "&":" y ","°":" grados ","“":" comillas ","”":" comillas ","\"":" comillas ","(":" abre paréntesis ",")":" cierra paréntesis "]
    enum Failure:Error {case limit}
    static func prepare(_ text:String)throws->String {
        guard (1...120).contains(text.utf16.count) else{throw Failure.limit}
        let chars=Array(text);var p=0,out=""
        while p<chars.count {
            let c=chars[p]
            if digit(c) != nil {
                let start=p
                while p<chars.count,digit(chars[p]) != nil {p+=1}
                out += " "+number(Array(chars[start..<p]))+" "
                if p+1<chars.count,(chars[p]=="." || chars[p]==","),digit(chars[p+1]) != nil {
                    out += chars[p]=="," ? " coma " : " punto ";p+=1
                    while p<chars.count,let d=digit(chars[p]) {out += small[d]+" ";p+=1}
                }
            }else{out += replacements[c] ?? String(c);p+=1}
        }
        let result=out.replacingOccurrences(of:"\\s+",with:" ",options:.regularExpression).trimmingCharacters(in:.whitespacesAndNewlines)
        guard !result.isEmpty,result.utf16.count<=1200 else{throw Failure.limit}
        return result
    }
}
