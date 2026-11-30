import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = name => readFileSync(new URL('../Sources/'+name, import.meta.url), 'utf8');
const music = read('NativeMyMusic.swift');
const recognition = read('NativeMusicRecognition.swift');
const account = read('NativeAcoustIDAccount.swift');
const lookup = read('NativeAcoustIDLookup.swift');
test('lookup is allowed without a personal key until service requires it', () => {
    const identify = recognition.split('func identify(_ audioURL:')[1].split('private func request(')[0];
    assert.doesNotMatch(identify, /guard let user else/);
    assert.match(identify, /request\("lookup", client: client, user: user/);
    assert.match(identify, /NativeAcoustIDKeychain.read\(\.active\) == user/);
    assert.match(lookup, /code == 4 \|\| code == 21/);
    assert.match(recognition, /path == "lookup", NativeAcoustIDLookup.requiresUserKey/);
    assert.doesNotMatch(music, /guard NativeMusicRecognition.hasActiveAccount|if NativeMusicRecognition.hasActiveAccount/);
});
test('authorization saves the personal key and resumes only the unfinished tracks', () => {
    assert.match(account, /openURL\(payload.link.url\)/);
    assert.match(account, /NativeAcoustIDKeychain.save\(payload.apikey, in: \.active\)/);
    assert.match(account, /onAuthorized\?\(\)/);
    assert.match(account, /DisclosureGroup\("Clave personal de AcoustID"/);
    assert.match(music, /ids.dropFirst\(max\(0, recognitionCompleted - recognitionBaseCompleted\)\)/);
    assert.match(music, /identify\(pending, resuming: true\)/);
    assert.match(music, /recognitionBaseCompleted \+ completed/);
    assert.match(music, /AcoustID recibe la huella acústica y la duración. El audio se queda en el dispositivo./);
});
test('one focus stop per song exposes the same actions as the visual menu', () => {
    assert.match(music, /@Environment\(\\\.accessibilityVoiceOverEnabled\)/);
    assert.match(music, /\.accessibilityActions \{ musicTrackActions\(file\) \}/);
    assert.match(music, /Menu\(MusicLocalized.format\("Acciones de %@", file.name\)\) \{ musicTrackActions\(file\) \}\s*\.accessibilityHidden\(voiceOverEnabled\)/);
    const actions = music.split('private func musicTrackActions(')[1].split('private func musicTrackRow(')[0];
    for (const label of ['Identificar canción','Editar información de la canción','Editar género','Añadir a carpeta','Añadir a lista de reproducción','Eliminar de la biblioteca']) assert.ok(actions.includes(label), label);
    assert.match(actions, /pendingRemoval = file/);
});
test('collection contents are collapsed and new controls translated', () => {
    assert.match(music, /DisclosureGroup\(album.name\)/);
    assert.match(music, /DisclosureGroup\(MusicLocalized.format\("%@, %d canciones", playlist.name/);
    assert.match(music, /case \.folders: musicFoldersSection/);
    assert.match(music, /case \.smartFolders: musicSmartFoldersSection/);
    for(const lang of ['en','de','fr','it','pt']) {
        const strings = read(lang+'.lproj/Localizable.strings');
        for (const key of ['Autorizar cuenta en AcoustID','AcoustID requiere que autorices tu cuenta para identificar canciones. Solo tienes que hacerlo una vez, salvo que la autorización caduque o se revoque.','Opciones de reproducción','Volver a Mi Música']) {
            assert.ok(strings.includes(JSON.stringify(key)+' = '),lang+': '+key);
        }
    }
});


test('organization screen offers its tasks directly rather than repeating the entry menu', () => {
    const organize = music.split('private var musicOrganizeSection:')[1].split('var body: some View')[0];
    assert.doesNotMatch(organize, /Menu\("Organizar mi música"\)/);
    for (const action of ['Importar canciones','Importar carpeta desde Archivos o nube','Identificar canciones visibles','Crear carpeta','Crear lista de reproducción','Crear carpeta inteligente']) assert.ok(organize.includes('Button("'+action+'")'), action);
});


test('manual recognition asks for informed consent once and does not restart while authorization is open', () => {
    assert.match(music, /@AppStorage\("mi-musica-acoustid-manual-consent-v1"\)/);
    const request = music.split('private func requestIdentification(')[1].split('private func identify(')[0];
    assert.match(request, /!showRecognitionAccount/);
    assert.match(request, /if recognitionConsent \{\s*identify\(ids\)/);
    assert.match(music, /if let ids = recognitionSelection \{\s*recognitionConsent = true\s*identify\(ids\)/);
});
test('music search includes title, artist and album and playback follows visible results', () => {
    assert.ok(music.includes('[$0.name, $0.artist ?? "", $0.album ?? ""].contains'));
    assert.ok(music.includes('queue: (collection ?? visibleFiles).map'));
});


test('AcoustID consent is revocable independently of account linking and disables automatic recognition', () => {
    assert.match(account, /@AppStorage\("mi-musica-acoustid-manual-consent-v1"\)/);
    assert.match(account, /Button\("Retirar permiso de identificación con AcoustID", role: .destructive\) \{\s*recognitionConsent = false\s*automatic = false/);
    assert.match(account, /automatic = false\s*recognitionConsent = false\s*linked = false/);
    for (const lang of ['en','de','fr','it','pt']) assert.ok(read(lang+'.lproj/Localizable.strings').includes('"Retirar permiso de identificación con AcoustID" = '), lang);
});

 test('track destination actions remain bounded and open a cancelable destination list', () => {
    const actions = music.split('private func musicTrackActions(')[1].split('private func musicTrackRow(')[0];
    assert.doesNotMatch(actions, /ForEach/);
    assert.ok(actions.includes('TrackDestination(trackID: file.id, isPlaylist: false)'));
    assert.ok(actions.includes('TrackDestination(trackID: file.id, isPlaylist: true)'));
    const picker = music.split('.sheet(item: $trackDestination)')[1].split('let libraryActions')[0];
    for (const fragment of ['ForEach(library.playlists)', 'ForEach(library.folders)', 'library.addToPlaylist(destination.trackID', 'library.assign(destination.trackID', 'Button("Cancelar") { trackDestination = nil }']) assert.ok(picker.includes(fragment), fragment);
    for (const lang of ['en','de','fr','it','pt']) for (const key of ['Añadir a carpeta','Añadir a lista de reproducción']) assert.ok(read(lang+'.lproj/Localizable.strings').includes(JSON.stringify(key)+' = '), lang+': '+key);
});

test('revoked identification permission stops manual batches and prevents applying in-flight matches', () => {
    const track = music.split('func recognizeTrack(')[1].split('func updateTrackInformation(')[0];
    assert.match(track, /guard Self.recognitionPermitted\(automatic: protectEdits\),/);
    assert.match(track, /try Task.checkCancellation\(\)\s*guard Self.recognitionPermitted\(automatic: protectEdits\) else \{ throw CancellationError\(\) \}/);
    assert.ok(music.includes('automatic ? "mi-musica-acoustid-auto" : "mi-musica-acoustid-manual-consent-v1"'));
    assert.match(music, /guard UserDefaults.standard.bool\(forKey: "mi-musica-acoustid-manual-consent-v1"\) else \{\s*throw CancellationError\(\)/);
    assert.ok(music.includes('recognitionTask == nil, recognitionConsent else { return }'));
});
