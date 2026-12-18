import Foundation
@main struct FragmentSmoke {
    static func main() {
        typealias F=ReaderNeuralTextFragments
        let source="  Hola, acción. Bonjour ! Grüße. Ciao, olá. 😀 e\u{301} 中文\n"+String(repeating:"x",count:120_001)+"  "
        var position=0
        var joined=""
        while position < source.utf16.count {
            guard let f=F.next(source,from:position,limit:1200) else { fatalError("gap") }
            precondition(f.start==position && f.end>position && f.end-position==f.text.utf16.count && f.end-position<=1200)
            joined += f.text; position=f.end
        }
        precondition(Array(joined.utf16)==Array(source.utf16))
        precondition(F.next("😀a",from:1,limit:2)==nil)
        precondition(F.next("😀a",from:0,limit:2)?.text=="😀")
        precondition(F.next("abc",from:0,limit:1)==nil)
        precondition(F.next("abc",from:3,limit:2)==nil)
        precondition(F.next("abc",from:-1,limit:2)==nil)
        precondition(F.next("ab cd ef",from:0,limit:6)?.text=="ab cd ")
        let long = String(repeating: "Árbol 😀 e\u{301} 中文. ", count: 100_000)
        var stream=F.Cursor(long)!
        var reconstructed=""
        while let f=stream.next(limit:1200) { reconstructed += f.text }
        precondition(Array(reconstructed.utf16)==Array(long.utf16))
        precondition(stream.position==long.utf16.count)
        var resumed=F.Cursor("ab😀cd",from:4)!
        precondition(resumed.next(limit:2)?.text=="cd" && resumed.position==6)
        precondition(resumed.next(limit:2)==nil)
        precondition(F.Cursor("ab😀cd",from:3)==nil)
        precondition(F.Cursor("",from:0)?.position==0)
        let export = "Capítulo 1. 😀 Acción.\n" + String(repeating: "z", count: 2500) + "  "
        for limit in [2,17,180,1200] {
            let parts=F.exportParts(export,limit:limit)!
            precondition(parts.allSatisfy{ !$0.isEmpty && $0.utf16.count<=limit })
            precondition(Array(parts.joined().utf16)==Array(export.utf16))
        }
        precondition(F.exportParts("    ",limit:2)==["  ","  "])
        precondition(F.exportParts("",limit:2)==[])
        precondition(F.exportParts(export,limit:1)==nil && F.exportParts(export,limit:1201)==nil)
        precondition(F.magpieSpokenText("  Hola,\ncontinuamos\r\n\nleyendo.\t¡Sí!  ") == "Hola, continuamos leyendo. ¡Sí!")
        precondition(F.magpieSpokenText("Árbol 😀 中文.") == "Árbol 😀 中文.")
        print("Neural text fragments smoke passed")
    }
}
