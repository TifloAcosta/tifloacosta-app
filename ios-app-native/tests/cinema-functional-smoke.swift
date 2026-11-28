import Foundation

@main
struct CinemaFunctionalSmoke {
    struct Row: Identifiable, Equatable { let id: Int; let value: String }
    static func main() {
        precondition(NativeCinemaRules.matches("  AMELIE ", fields: ["Amélie"]))
        precondition(NativeCinemaRules.matches("1999", fields: ["Film", "1999"]))
        precondition(!NativeCinemaRules.matches("unknown", fields: ["Film"]))
        precondition(NativeCinemaRules.matches("espana", fields: ["España"]))
        precondition(NativeCinemaRules.matches("STRASSE", fields: ["Die Straße"]))
        precondition(NativeCinemaRules.matches("coeur", fields: ["Le cœur"]))
        precondition(NativeCinemaRules.matches("aether", fields: ["Æther"]))
        precondition(NativeCinemaRules.matches("francais", fields: ["Le français"]))
        precondition(NativeCinemaRules.matches("uber", fields: ["Über uns"]))
        precondition(NativeCinemaRules.ranked(["Un Titanic", "Titanic II", "Titanic"], query: "TITANIC") { [$0] } ==
                     ["Titanic", "Titanic II", "Un Titanic"])
        precondition(NativeCinemaRules.permits("all", all: "all", actual: "it"))
        precondition(!NativeCinemaRules.permits("es", all: "all", actual: "it"))
        precondition(NativeCinemaRules.seekTarget(position: 12.5, delta: -30, duration: 300) == 0)
        precondition(NativeCinemaRules.seekTarget(position: 295.5, delta: 30, duration: 300) == 300)
        precondition(NativeCinemaRules.seekTarget(position: 12.25, delta: 30, duration: 0) == 42.25)
        precondition(NativeCinemaRules.seekTarget(position: .nan, delta: 30, duration: 300) == nil)
        precondition(NativeCinemaRules.orderedParts([(2,3,"b"),(3,3,"c"),(1,3,"a")]) == ["a","b","c"])
        precondition(NativeCinemaRules.orderedParts([(1,3,"a"),(3,3,"c")]) == nil)
        precondition(NativeCinemaRules.orderedParts([(1,2,"a"),(1,2,"b")]) == nil)
        precondition(NativeCinemaRules.orderedParts([(1,2,"a"),(2,3,"b")]) == nil)
        let rows = (0..<100).map { Row(id: $0, value: "old") }
        let updated = NativeCinemaRules.upsert(Row(id: 4, value: "new"), in: rows)
        precondition(updated.count == 100 && updated.first?.value == "new" && updated.filter { $0.id == 4 }.count == 1)
        let added = NativeCinemaRules.upsert(Row(id: 101, value: "new"), in: rows)
        precondition(added.count == 100 && added.last?.id == 98)
        precondition(NativeCinemaRules.canDeclareEmpty(completed: true, count: 0, unavailable: 0, partial: 0, attempted: 1))
        precondition(!NativeCinemaRules.canDeclareEmpty(completed: true, count: 0, unavailable: 1, partial: 0, attempted: 1))
        precondition(!NativeCinemaRules.canDeclareEmpty(completed: true, count: 0, unavailable: 0, partial: 1, attempted: 1))
        precondition(!NativeCinemaRules.canDeclareEmpty(completed: true, count: 0, unavailable: 0, partial: 0, attempted: 0))
        let keys = ["first", "second", "third"]
        precondition(NativeCinemaRules.preferredPartIndex(keys: keys, recent: [("second", false), ("first", true)], fromBeginning: false) == 1)
        precondition(NativeCinemaRules.preferredPartIndex(keys: keys, recent: [("second", true)], fromBeginning: false) == 2)
        precondition(NativeCinemaRules.preferredPartIndex(keys: keys, recent: [("third", true)], fromBeginning: false) == 0)
        precondition(NativeCinemaRules.preferredPartIndex(keys: keys, recent: [("second", false)], fromBeginning: true) == 0)
        precondition(NativeCinemaRules.preferredPartIndex(keys: keys, recent: [("unrelated", false)], fromBeginning: false) == 0)
        struct Version: Equatable { let name: String; let group: [String]?; let video: Bool }
        let video = Version(name: "Film.mp4", group: ["es","folder1","film"], video: true)
        let audio = Version(name: "Film.mp3", group: ["es","folder1","film"], video: false)
        let otherLanguage = Version(name: "Film.mp4 latino", group: ["latino","folder1","film"], video: true)
        let otherEpisode = Version(name: "Film 2.mp3", group: ["es","folder1","film 2"], video: false)
        let external = Version(name: "External", group: nil, video: false)
        let values = [video, otherLanguage, external, otherEpisode, audio]
        precondition(NativeCinemaRules.preferAudioVersions(values, group: { $0.group }, isVideo: { $0.video }) ==
                     [audio, otherLanguage, external, otherEpisode, video])
        precondition(NativeCinemaRules.preferAudioVersions([video], group: { $0.group }, isVideo: { $0.video }) == [video])
        precondition(NativeCinemaRules.preferAudioVersions([audio,video], group: { $0.group }, isVideo: { $0.video }) == [audio,video])
        var progress = NativeCinemaSearchProgress(planned: ["a", "b", "c", "d", "e", "f", "a"])
        precondition(progress.total == 6 && progress.completed == 0 && progress.percent == 0)
        precondition(!progress.finish("external") && progress.completed == 0)
        precondition(!progress.finish("a") && progress.percent == 16)
        precondition(!progress.finish("a") && progress.completed == 1)
        precondition(progress.finish("b") && progress.percent == 33)
        precondition(progress.finish("c") && progress.percent == 50)
        precondition(!progress.finish("d") && progress.percent == 66)
        precondition(progress.finish("e") && progress.percent == 83)
        precondition(!progress.finish("f") && progress.percent == 100)
        var one = NativeCinemaSearchProgress(planned: ["a"])
        precondition(!one.finish("a") && one.percent == 100)
        var empty = NativeCinemaSearchProgress()
        precondition(!empty.finish("a") && empty.total == 0 && empty.percent == 0)
        print("Cinema: 45 functional checks passed")
    }
}
