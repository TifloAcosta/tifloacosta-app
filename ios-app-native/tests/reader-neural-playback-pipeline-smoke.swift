import Foundation
@main struct PlaybackPipelineSmoke {
    static func main() throws {
        var pcm = ReaderLocalPCM(limit: 100)
        try pcm.append([0.25,-0.25],cancelled:{false}); let wav = try pcm.finish(cancelled:{false})
        let source = "Hola.    😀 Acción.\n" + String(repeating:"x",count:10000)
        let p = ReaderNeuralPlaybackPipeline(text:source,limit:4)!
        let a = p.reserve()!, b = p.reserve()!
        precondition(p.reserve()==nil && p.position==0)
        precondition(p.generated(b.ticket,wav:wav) && p.beginPlayback()==nil)
        precondition(p.generated(a.ticket,wav:wav))
        guard case .speech(let active,_) = p.beginPlayback() else { fatalError() }
        p.pause(); precondition(p.reserve()==nil && p.beginPlayback()==nil && !p.completed(active) && p.position==0)
        p.resume(); precondition(p.completed(active) && p.position==a.ticket.end)
        p.stop(); precondition(!p.generated(b.ticket,wav:wav) && !p.completed(b.ticket))
        p.resume(); precondition(p.seek(0))
        let bad=p.reserve()!;precondition(!p.generated(bad.ticket,wav:Data([0])) && p.position==0)
        var joined="", count=0
        while !p.finished {
            guard let request=p.reserve() else{fatalError("gap")}
            joined += request.text
            if p.needsAudio(request){precondition(p.generated(request.ticket,wav:wav))}
            guard let clip=p.beginPlayback() else{fatalError("not ready")}
            switch clip {case .speech(let t,_),.whitespace(let t):precondition(p.completed(t));count+=1}
        }
        precondition(Array(joined.utf16)==Array(source.utf16) && p.position==source.utf16.count && count>2000)
        let e=ReaderNeuralPlaybackPipeline(text:"😀a",limit:2)!
        precondition(!e.seek(1) && e.position==0)
        print("Neural playback pipeline smoke passed")
    }
}
