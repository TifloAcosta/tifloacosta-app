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
        print("Neural text fragments smoke passed")
    }
}
