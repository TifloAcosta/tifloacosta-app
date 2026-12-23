import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const path='android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const source=readFileSync(path+'NativeCinemaScreen.kt','utf8');
test('cinema root follows iOS 1.8 navigation and lists the active player once',()=>{
  const home=source.slice(source.indexOf('"home" -> {'),source.indexOf('"discovery" -> {'));
  const destinations=['searchWorks','favorites','platforms','personal','offlinePersonal','history','discovery'];
  let last=-1;
  for(const name of destinations){
    const pos=home.indexOf(name,last+1);
    assert.ok(pos>last,name);
    last=pos;
  }
  assert.equal((home.match(/NativeStreamTransport\(\)/g)||[]).length,1);
  assert.match(source,/page != "home" && activeStream.cinema/);
  assert.equal((home.match(/NativeHomeDestinationRow/g)||[]).length,7);
});
test('one search queries the approved native catalogues with language filters and local files',()=>{
  assert.match(source,/nativeSearchIds = setOf\("audesc-es", "audesc-latino", "tape-territory", "movies-for-the-blind", "arte"\)/);
  assert.match(source,/val searchSources = if \(globalSearch\) NativeCinemaDirectory.searchable\(searchLanguage,searchKind\) else sources/);
  assert.match(source,/NativeCinemaIndex.load\(context,source.id,refresh\)/);
  assert.match(source,/NativeCinemaInternational.load\(source.id\)/);
  assert.match(source,/NativeCinemaInternational.matches\(it,phrase\)/);
  assert.match(source,/NativeCinemaPersonal.snapshot\(context\).items.filter/);
  assert.match(source,/NativeCinemaPersonal.file\(context,it\) != null/);
  assert.match(source,/hits.isEmpty\(\) && internationalHits.isEmpty\(\) && personalHits.isEmpty\(\) -> t\(if\(partial \|\| stale\)/);
  assert.match(source,/NativeCinemaDrive.approvedRoot\(context,hit.source\)/);
  assert.match(source,/hit.folderIds.firstOrNull\(\)==root/);
  assert.match(source,/NativeStreamPlaybackService.startCinemaParts\(context, internationalParts\(work,language\),index\)/);
  assert.match(source,/NativeStreamPlaybackService.startPersonalCinema\(context,row.id\)/);
  assert.match(source,/onAccountSearch\(query.trim\(\),searchLanguage,searchKind\)/);
  assert.match(source,/NativeAudiocinematecaScreen\(language, initialQuery = globalQuery, initialCategory = globalKind,/);
  assert.match(source,/if\(job!=null\) TextButton\(onClick=\{ job\?\.cancel\(\) \}\)/);
});
test('discovery offers the same official specialized directories, not unverified matches',()=>{
  for(const url of ['https://adp.acb.org/adp-search','https://audiodescription.culture.gouv.fr/','https://audiodescription.beta.gouv.fr/recherche?is_free=1','https://hoerfilm.info/mediatheken.html','https://ciecandoscherzando.it/audiodescrizioni/']) assert.ok(source.includes(url));
  assert.match(source,/NativeCinemaDirectory.discovery.filter/);
  assert.match(source,/directories.isEmpty\(\).*t\("noDiscovery"\)/);
  assert.match(source,/open\(directory.third\)/);
  assert.match(source,/require\(uri.scheme == "https" && !uri.host.isNullOrBlank\(\) && uri.userInfo == null\)/);
});
test('new cinema copy localizes six languages',()=>{
  for(const key of ['searchWorks','discovery','allLanguages','adLanguage','searchScope','discoveryInfo','freeFilms','noDiscovery']){
    const row=source.split('\n').find(line=>line.includes('"'+key+'" to listOf('));
    assert.ok(row,key);
    assert.equal((row.slice(row.indexOf('listOf(')).match(/"[^"]+"/g)||[]).length,6,key);
  }
});

const rules=readFileSync(path+'NativeCinemaSearchRules.kt','utf8');
const external=readFileSync(path+'NativeCinemaExternalSearchScreen.kt','utf8');
test('kind filter only uses actual categories and labels unconfirmed matches',()=>{
  assert.match(rules,/kinds = listOf\("allKinds", "peliculas", "series", "documentales", "cortometrajes"\)/);
  assert.match(rules,/folders.drop\(1\).asReversed\(\)/);
  assert.match(rules,/selected == "allKinds" \|\| actual == null \|\| actual == selected/);
  assert.match(source,/NativeCinemaSearchRules.driveKind\(it.folders\)/);
  assert.match(source,/NativeCinemaSearchRules.permitsKind\(searchKind,it.second\)/);
  assert.match(source,/kindPartial = kindPartial \|\| filtered.second/);
  assert.match(source,/Text\(t\("kindUnknown"\)\)/);
  assert.match(source,/searchLanguage == "allLanguages" && searchKind == "allKinds"/);
  assert.match(source,/NativeCinemaSearchRules.audioLanguageMatches\(audioLanguage,it.language\)/);
  assert.match(readFileSync(path+'NativeCinemaInternational.kt','utf8'),/NativeCinemaSearchRules.arteKind\(p.optString\("genrePresse"\)\)/);
});
test('external title searches are scoped, encoded and only open after an action',()=>{
  assert.match(rules,/URLEncoder.encode\(value, "UTF-8"\)/);
  assert.match(rules,/if \(source.id == "rtp-play"\) return "www.rtp.pt\/play"/);
  assert.match(rules,/https:\/\/www.google.com\/search\?q=/);
  assert.match(rules,/provider_filter/);
  assert.match(source,/NativeCinemaDirectory.externalSearchable|fun externalSearchable/);
  assert.match(source,/onClick = \{ externalSearchOpen = true \}/);
  assert.match(external,/NativeHomeDestinationRow\(t\("externalAll"\)\) \{ open\(url\) \}/);
  assert.match(external,/NativeHomeDestinationRow\(t\("externalTitleSearch"\)\) \{ open\(url\) \}/);
  assert.match(external,/require\(uri.scheme == "https" && !uri.host.isNullOrBlank\(\) && uri.userInfo == null\)/);
  assert.doesNotMatch(external,/LaunchedEffect|HttpURLConnection|fetch\(/);
});
