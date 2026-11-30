import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=n=>readFileSync(new URL('../Sources/'+n,import.meta.url),'utf8');
const main=read('NativeAccessibleCinema.swift');
const drive=read('NativeCinemaPublicDrive.swift');
const cache=read('NativeAudiocinematecaCache.swift');
const browser=read('NativeAudiocinematecaBrowser.swift');
const history=read('NativeCinemaHistory.swift');

test('Spanish combines both variants, keeps existing persisted indices and queries Audiocinemateca once',()=>{
  assert.match(main,/case german = "Alemán"[\s\S]*?case spanish = "Español"/);
  assert.ok(main.includes('[.all, .spanish, .spain, .latino, .english'));
  assert.ok(main.includes('AccessibleCinemaLanguage.allCases.firstIndex(of: searchLanguageChoices[index])'));
  assert.ok(main.includes('selectedLanguage.includes(source.1)'));
  assert.ok(main.includes('selectedLanguage == .all || selectedLanguage == .spanish || (selectedLanguage == .spain'));
  assert.equal((main.match(/planned\.append\("audiocinemateca"\)/g)||[]).length,1);
});

test('title search uses authoritative complete central snapshot or explicitly stale local snapshot, not unlimited Drive traversal',()=>{
  assert.ok(drive.includes('snapshots[sourceID] = central'));
  assert.ok(drive.includes('centralChecked.removeValue(forKey: sourceID)'));
  assert.ok(drive.includes('if centralConfigured || !refresh'));
  assert.ok(drive.includes('cached.stale = true'));
  assert.ok(drive.includes('throw NativeCinemaPublicDriveError.unavailable'));
  assert.ok(drive.indexOf('if centralConfigured || !refresh') < drive.indexOf('while state.offset < state.queue.count'));
  assert.ok(drive.includes('state.pages.count - initialPageCount >= 12'));
  assert.ok(drive.includes('return result(state, incomplete: true)'));
  assert.ok(drive.includes('configuration.timeoutIntervalForResource = 60'));
  assert.ok(drive.includes('CentralIndexFailure.decoding'));
  assert.ok(drive.includes('CentralIndexFailure.metadata'));
  assert.ok(drive.includes('CentralIndexFailure.entry'));
});

test('authenticated search reuses the same successfully refreshed account catalogue and never falls back on denial or invalid account',()=>{
  assert.ok(main.includes('NativeAudiocinematecaCache.shared.searchEntries(account: account)'));
  assert.ok(browser.includes('NativeAudiocinematecaCache.shared.refresh(account: account)'));
  assert.ok(cache.includes('snapshot.stamp == accountStamp(account)'));
  assert.ok(cache.includes('Date().timeIntervalSince(snapshot.date) < 300'));
  assert.ok(cache.includes('remember(entries, account: account, version: version)'));
  assert.ok(cache.includes('try? Self.clear()'));
  const search=cache.slice(cache.indexOf('func searchEntries('),cache.indexOf('func refresh(account:'));
  assert.match(search,/catch NativeAudiocinematecaCatalogueError.denied[\s\S]*?throw NativeAudiocinematecaCatalogueError.denied/);
  assert.match(search,/catch NativeAudiocinematecaCatalogueError.invalidAccount[\s\S]*?throw NativeAudiocinematecaCatalogueError.invalidAccount/);
  assert.ok(search.includes('SearchCatalogue(entries: entries, stale: true)'));
  assert.ok(main.includes('staleSources.append("Audiocinemateca")'));
  assert.ok(main.includes('if catalogue.stale'));
});

test('accessibility progress distinguishes successful catalogues from attempts and history groups continuation separately',()=>{
  assert.ok(main.includes('Catálogos consultados correctamente: %d'));
  assert.ok(main.includes('if !result.incomplete && !result.stale { consultedCatalogues += 1 }'));
  assert.ok(main.includes('Text(audioCatalogueWarning).accessibilityAddTraits(.updatesFrequently)'));
  assert.ok(!main.includes('NavigationLink("Continuar viendo o escuchando")'));
  assert.ok(history.includes('Section("Continuar viendo o escuchando")'));
  assert.ok(history.includes('Section("Obras finalizadas")'));
  assert.ok(history.includes('ForEach(store.entries.filter { !$0.finished })'));
  assert.ok(history.includes('ForEach(store.entries.filter { $0.finished })'));
  assert.ok(history.includes('historyRow(recent, autoResume: true)'));
  assert.ok(history.includes('historyRow(recent, autoResume: false)'));
  assert.ok(history.includes('Eliminar del historial'));
  for(const lang of ['en','de','fr','it','pt'])for(const key of ['Español','Español latino','Catálogos consultados correctamente: %d','Obras finalizadas','Inicia sesión en Audiocinemateca para buscar en su catálogo.'])assert.ok(read(lang+'.lproj/Localizable.strings').includes(JSON.stringify(key)+' = '),lang+': '+key);
});


test('unchanged authenticated catalogue version reuses parsed entries without decompressing again',()=>{
  const refresh=cache.slice(cache.indexOf('private func refreshAuthenticated('));
  const checked=refresh.indexOf('let version = digest(versionData)');
  const reuse=refresh.indexOf('snapshot.version == version');
  const disk=refresh.indexOf('let url = try Self.location()');
  assert.ok(checked >= 0 && reuse > checked && disk > reuse);
  assert.match(refresh,/snapshot.stamp == accountStamp\(account\),\s*snapshot.version == version/);
  assert.match(refresh,/remember\(snapshot.entries, account: account, version: version\)/);
  assert.ok(refresh.indexOf('current.password == account.password') < reuse);
});


test('provider searches are structured siblings with cancellation and progressive publishing',()=>{
  const body=main.slice(main.indexOf('private func performRemoteSearch'),main.indexOf('private func searchAudioCatalogue'));
  for(const name of ['audio','english','french','drive']) assert.ok(body.includes('async let '+name+': Void'));
  assert.ok(body.includes('await (audio, english, french, drive)'));
  assert.ok(main.includes('guard !Task.isCancelled, submittedSearch == request else { return }'));
  assert.ok(main.includes('driveResults.append(contentsOf: partial.hits)'));
  assert.ok(main.includes('finishSearchCatalogue("audiocinemateca", request: request)'));
});
test('authenticated catalogue buffers bounded chunks without removing streaming size checks',()=>{
  const client=read('NativeAudiocinematecaCatalogue.swift');
  assert.ok(client.includes('session.bytes(for:'));
  assert.ok(client.includes('data.count + chunk.count < limit'));
  assert.ok(client.includes('data.append(contentsOf: chunk)'));
  assert.ok(client.includes('try Task.checkCancellation()'));
  assert.ok(client.includes('http.statusCode == 401 || http.statusCode == 403'));
  assert.ok(client.includes('data.starts(with: magic)'));
});
