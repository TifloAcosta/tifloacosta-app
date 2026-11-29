import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = name => readFileSync(new URL('../Sources/'+name, import.meta.url), 'utf8');
const main = read('NativeAccessibleCinema.swift');
const drive = read('NativeCinemaPublicDrive.swift');
const browser = read('NativeCinemaPublishedDriveBrowser.swift');

test('Audesc uses the same correctly named provider with two independent language variants', () => {
    assert.doesNotMatch(main, /Universo Audesc Latina/);
    assert.match(main, /name: "Universo Audesc Latino"/);
    assert.match(main, /source.id == "audesc-es" \? "Español de España" : "Español latino"/);
    assert.match(main, /NavigationLink\("Universo Audesc"\)/);
});

test('Legacy explicit Drive refresh retains checkpoints, handles retries and reports incomplete coverage without unbounded title searches', () => {
    assert.doesNotMatch(drive, /pages < 40|timeIntervalSince\(started\) < 20|result.hits.count < 100/);
    assert.match(drive, /while state.offset < state.queue.count/);
    assert.match(drive, /if centralConfigured \|\| !refresh/);
    assert.match(drive, /state.pages.count - initialPageCount >= 12/);
    assert.match(drive, /state.seenFolders.insert\(entry.id\).inserted/);
    assert.match(drive, /state.pages.contains\(Cursor\(folderID: folder.id, token: next\)\)/);
    assert.match(drive, /snapshots\[sourceID\] = state/);
    assert.match(drive, /try Task.checkCancellation\(\)/);
    assert.match(drive, /pageSize: 500/);
    assert.match(drive, /for attempt in 0\.\.<3/);
    assert.match(drive, /if page.incomplete \{ state.failed = true \}/);
    assert.match(drive, /application\/vnd.google-apps.shortcut/);
    assert.match(drive, /hit.path.dropFirst\(\).map\(\\\.name\)/);
});

test('only complete metadata snapshots are stored locally without resource keys, and selection revalidates the live tree', () => {
    assert.match(drive, /guard let date = snapshot.completed, !snapshot.failed/);
    assert.match(drive, /resourceKey: nil/);
    assert.match(drive, /pageCursor: nil/);
    assert.match(drive, /options: \[\.atomic, \.completeFileProtection\]/);
    assert.match(drive, /Date\(\).timeIntervalSince\(value.date\) <= 86_400/);
    assert.match(drive, /Date\(\).timeIntervalSince\(\$0\) < 900/);
    assert.match(drive, /cached.stale = true/);
    assert.match(drive, /failure == \.denied \|\| failure == \.noLongerAvailable/);
    assert.match(browser, /resolveSearchHit\(hit\)/);
    assert.match(drive, /let targets = Array\(hit.path.dropFirst\(\)\) \+ \[hit.entry\]/);
    assert.match(drive, /page.entries.first\(where: \{ \$0.id == target.id \}\)/);
    assert.match(drive, /throw NativeCinemaPublicDriveError.noLongerAvailable/);
});

test('each of 26 directory entries has either a direct catalogue route or an explicit external search, never fabricated availability', () => {
    const directory = main.split('private enum AccessibleCinemaDirectory')[1].split('struct NativeAccessibleCinemaScreen')[0];
    const ids = [...directory.matchAll(/\.init\(id: "([^"]+)"/g)].map(x => x[1]);
    assert.equal(ids.length, 26);
    assert.equal(new Set(ids).size, 26);
    const direct = ['audesc-es','audesc-latino','audiocinemateca','tape-territory','movies-for-the-blind'];
    for (const id of direct) assert.ok(main.includes('"'+id+'"'));
    const external = ids.filter(x => !direct.includes(x));
    assert.equal(external.length, 21);
    assert.match(main, /eligibleSources.filter \{\s*!\["audesc-es", "audesc-latino", "audiocinemateca", "tape-territory", "movies-for-the-blind"\].contains\(\$0.id\)/);
    assert.match(main, /ForEach\(externalSearchSources\)/);
    assert.match(main, /combinedExternalSearchURL/);
    assert.match(main, /providerSearchURL\(source\)/);
    assert.match(main, /Estos catálogos no se consultan automáticamente/);
    assert.match(main, /adpSearchURL\(provider: provider\)/);
    assert.match(main, /frenchDiscoveryURL\(freeOnly: true\)/);
    assert.match(main, /No hay resultados confirmados/);
});

test('all new search labels translated, progressive results and explicit stale status accessible', () => {
    const keys = ["Universo Audesc Latino","Español latino","%@: %d páginas consultadas","%@: índice anterior, pendiente de actualizar","Índice anterior, pendiente de actualizar: ","Los resultados corresponden únicamente a los catálogos consultados. Las demás plataformas requieren una búsqueda externa.","Actualizar índice de Universo Audesc","Buscar en plataformas externas","Estos catálogos no se consultan automáticamente. Abre la plataforma o busca el título en su web. Comprueba que la obra tenga audiodescripción.","Buscar en la plataforma original","Buscar título en la web","Buscadores especializados","Buscar en todas las webs de estas plataformas"];
    for(const lang of ['en','de','fr','it','pt']) {
        const strings = read(lang+'.lproj/Localizable.strings');
        for (const key of keys) assert.ok(strings.includes(JSON.stringify(key)+' = '),lang+': '+key);
    }
    assert.match(main, /driveSearchProgress/);
    assert.match(main, /staleSources/);
    assert.match(main, /submittedSearch = nil/);
    assert.match(main, /Text\(driveSearchProgress\).accessibilityAddTraits\(\.updatesFrequently\)/);
});

test('authorized central index uses the dedicated HTTPS host and validates catalogue; ARTE uses documented French AD feed',()=>{
    const plist=read('Info.plist');
    assert.match(plist, /<key>TifloCinemaCentralIndexBaseURL<\/key><string>https:\/\/multicines\.tifloacosta\.com\/multicines-indice\/<\/string>/);
    assert.ok(drive.includes('["tifloacosta.com", "www.tifloacosta.com", "multicines.tifloacosta.com"].contains(base.host ?? "")'));
    assert.ok(drive.includes('base.scheme == "https"'));
    assert.ok(drive.includes('base.port == nil || base.port == 443'));
    assert.ok(drive.includes('base.path == "/multicines-indice/" || base.path == "/multicines-indice"'));
    assert.ok(drive.includes('http.url == url'));
    assert.ok(drive.includes('Date().timeIntervalSince(date) < 12 * 3600'));
    assert.ok(drive.includes('Date().timeIntervalSince($0) < 12 * 3600'));
    assert.ok(drive.includes('Date().timeIntervalSince(completed) >= 7 * 3600'));
    assert.ok(drive.includes('found.stale = true'));
    assert.match(drive, /value.schema == 1, value.complete, value.sourceID == sourceID/);
    assert.match(drive, /value.rootID == rootID/);
    assert.match(drive, /item.resourceKey == nil/);
    assert.match(drive, /hit.pageCursor == nil/);
    assert.match(drive, /fetchCentral\(sourceID, rootID: root.id\)/);
    assert.match(main, /https:\/\/www.arte.tv\/static\/opa_static\/audiodescription\/fr.json/);
    assert.match(main, /program\["videoRightsBegin"\]/);
    assert.match(main, /program\["videoRightsEnd"\]/);
    assert.match(main, /guard begins <= now, now < ends/);
    assert.match(main, /url.path.hasPrefix\("\/fr\/videos\/"\)/);
    assert.match(main, /arteChecked = !catalogue.incomplete/);
    assert.match(main, /!\(\$0.id == "arte" && arteChecked\)/);
});

test('external discovery includes RAI documentary coverage and official Canadian DV terminology', () => {
    assert.match(main, /id: "rai-play-sound", name: "RaiPlay Sound",\s*languages: \[\.italian\], kinds: \[\.film, \.series, \.documentary, \.short\]/);
    assert.ok(read('NativeRaiPlaySoundScreen.swift').includes('Audiodescrizioni-Tutti-i-podcast-f93943af-3ab2-4bc8-b6bf-c288ccd4f755.html'));
    assert.ok(main.includes('source.id == "nfb" ? "(\\"described video\\" OR \\"audio description\\")" : qualifier'));
    assert.ok(main.includes('OR \\"described video\\" OR audiodescripción'));
    assert.match(main, /term \+ " " \+ providerQualifier/);
});

test('search progress reports actual completed catalogue attempts, VoiceOver milestones and cancellation',()=>{
    const keys=["%d de %d catálogos procesados (%d%%)","Búsqueda finalizada con limitaciones. Resultados: %d.","Búsqueda finalizada. Resultados: %d.","Búsqueda cancelada. Se conservan los resultados obtenidos."];
    for(const lang of ['en','de','fr','it','pt'])for(const key of keys)assert.ok(read(lang+'.lproj/Localizable.strings').includes(JSON.stringify(key)+' = '),lang+': '+key);
    assert.ok(main.includes('NativeCinemaSearchProgress(planned: planned)'));
    assert.ok(main.includes('ProgressView(value: Double(searchProgress.completed), total: Double(searchProgress.total))'));
    assert.ok(main.includes('.accessibilityValue(Text(searchProgressDescription))'));
    assert.ok(main.includes('guard UIAccessibility.isVoiceOverRunning else { return }'));
    assert.ok(main.includes('searchCancelled = true'));
    for(const id of ['audiocinemateca','tape-territory','movies-for-the-blind','arte'])assert.ok(main.includes('finishSearchCatalogue("'+id+'", request: request)'));
    assert.ok(main.includes('finishSearchCatalogue(sourceID, request: request)'));
    assert.ok(main.includes('guard !Task.isCancelled, submittedSearch == request else { return }'));
    assert.ok(read('NativeCinemaRules.swift').includes('completed < total && percent / 25 > previous'));
});

test('external search targets RTP Play instead of help pages and recognizes German and Portuguese AD terminology',()=>{
    assert.ok(main.includes('if source.id == "rtp-play" { return "www.rtp.pt/play" }'));
    assert.ok(main.includes('externalSearchSources.compactMap { providerSearchScope($0) }'));
    assert.ok(main.includes('guard let host = providerSearchScope(source)'));
    assert.ok(main.includes('Audiodeskription OR Hörfassung OR Hörfilm'));
    assert.ok(main.includes('audiodescrição OR'));
    assert.ok(read('NativeCinemaRules.swift').includes('static func titleSearchKey'));
});

test('large search results reuse prepared queries, bound partial refreshes and preserve distinct identities',()=>{
    const rules=read('NativeCinemaRules.swift');
    assert.ok(rules.includes('struct PreparedQuery'));
    assert.ok(rules.includes('return buckets.flatMap'));
    assert.ok(drive.includes('lastPartialUpdate.duration(to: updateTime) >= .seconds(1)'));
    assert.ok(drive.includes('let prepared = NativeCinemaRules.PreparedQuery(term)'));
    assert.ok(main.includes('NativeCinemaRules.uniqueResults(rows'));
    assert.ok(main.includes('Mostrando %d de %d resultados'));
    for(const lang of ['en','de','fr','it','pt'])assert.ok(read(lang+'.lproj/Localizable.strings').includes('"Mostrando %d de %d resultados" = '));
});

test('an older index without matches is not a definitive empty search',()=>{
    assert.ok(main.includes('stale: staleSources.count'));
    assert.ok(read('NativeCinemaRules.swift').includes('attempted > 0 && stale == 0'));
});
