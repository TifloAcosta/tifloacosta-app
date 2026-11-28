import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const languages=['en','pt','fr','it','de'];
const six=['es',...languages];
const source=path.join(root,'Sources');
const share=path.join(root,'ShareExtension');
function swiftFiles(dir){
  return fs.readdirSync(dir,{withFileTypes:true}).flatMap(e=>{
    const p=path.join(dir,e.name);
    return e.isDirectory()?swiftFiles(p):e.name.endsWith('.swift')?[p]:[];
  });
}
function readDict(file){
  const raw=fs.readFileSync(file,'utf8');
  const map=new Map();
  for(const [,key,value] of raw.matchAll(/^"((?:\\.|[^"\\])*)"\s*=\s*"((?:\\.|[^"\\])*)";\s*$/gm)){
    assert.ok(!map.has(key),file+': duplicate '+key);
    assert.ok(value.trim().length,file+': empty '+key);
    map.set(key,value);
  }
  return map;
}
const main=new Map(languages.map(l=>[l,readDict(path.join(source,l+'.lproj','Localizable.strings'))]));
const ext=new Map(six.map(l=>[l,readDict(path.join(share,'Localizations',l+'.lproj','Localizable.strings'))]));
const sig=value=>[...value.replace(/%%/g,'').matchAll(/%(?:\d+\$)?[-+0 #]*\d*(?:\.\d+)?(?:hh|ll|[hlLzjt])?[@diufFeEgGxXoscpaA]/g)].map(m=>m[0].replace(/%\d+\$/,'%')).sort().join('|');
const line=(s,i)=>s.slice(0,i).split('\n').length;
function collect(files,patterns){
  const found=new Map();
  for(const file of files){
    const s=fs.readFileSync(file,'utf8');
    for(const pattern of patterns){
      for(const match of s.matchAll(pattern)){
        const key=match[1];
        if(!key||key.includes('\\(')||!/[A-Za-zÁÉÍÓÚáéíóúñÑ]/.test(key)) continue;
        if(!found.has(key))found.set(key,path.relative(root,file)+':'+line(s,match.index));
      }
    }
  }
  return found;
}
const literal=/\b(?:MusicLocalized\.(?:message|format)|NativeAppLanguage\.message)\s*\(\s*"((?:\\.|[^"\\])*)"/g;
const sharedLiteral=/\bShareLocale\.(?:message|format)\s*\(\s*"((?:\\.|[^"\\])*)"/g;
const ui=/\b(?:Link|Menu|ProgressView|ContentUnavailableView|ShareLink|GroupBox|ControlGroup|Slider|Stepper|DatePicker|accessibilityValue|accessibilityRotor|accessibilityCustomContent|accessibilityAction\(\s*named:\s*Text|accessibilityLabel|accessibilityHint|Label|Text|Button|Section|Toggle|Picker|NavigationLink|DisclosureGroup|LabeledContent|TextField|SecureField|navigationTitle|alert|confirmationDialog|IntentDescription)\s*\(\s*"((?:\\.|[^"\\])*)"/g;
const intent=/\bLocalizedStringResource\s*=\s*"((?:\\.|[^"\\])*)"/g;
const shortTitle=/\bshortTitle:\s*"((?:\\.|[^"\\])*)"/g;
const properNames=new Set(['ISBN','iOS','TifloAcosta','Google','YouTube','Audio Description Project','Portail de l’audiodescription','hörfilm.info','CiecandoScherzando','RTP Play']);
function missing(found,dicts,exceptions=new Set()){
  const result=[];
  for(const [key,where] of found){
    if(exceptions.has(key)||/^\d+$/.test(key))continue;
    const absent=[...dicts].filter(([,d])=>!d.has(key)).map(([l])=>l);
    if(absent.length)result.push({key,where,absent});
  }
  return result;
}
const appFiles=swiftFiles(source), extensionFiles=swiftFiles(share);
test('release localization: catalog integrity and interpolation signatures',()=>{
  for(const [name,dicts] of [['app',main],['share',ext]]){
    const baseline=dicts.values().next().value;
    for(const [lang,d] of dicts){
      assert.deepEqual([...baseline.keys()].filter(k=>!d.has(k)),[],name+' '+lang+' missing keys');
      assert.deepEqual([...d.keys()].filter(k=>!baseline.has(k)),[],name+' '+lang+' extra keys');
      for(const [key,value] of d)assert.equal(sig(value),sig(key),name+' '+lang+' placeholder mismatch '+key);
    }
    console.log(name+' catalog: '+baseline.size+' keys in '+dicts.size+' languages');
  }
});
test('release localization: every explicit localized runtime key is present',()=>{
  const keys=collect(appFiles,[literal]), shareKeys=collect(extensionFiles,[sharedLiteral]);
  const gaps=[...missing(keys,main),...missing(shareKeys,ext)];
  console.log('LOCALIZATION_RUNTIME_SCAN '+JSON.stringify({appSwiftFiles:appFiles.length,shareSwiftFiles:extensionFiles.length,appKeys:keys.size,shareKeys:shareKeys.size,missing:gaps}));
  assert.deepEqual(gaps,[],'Runtime translation keys missing');
});
test('release localization: expanded navigation, controls and App Intents inventory',()=>{
  const controls=collect(appFiles,[ui,intent,shortTitle]);
  const gaps=missing(controls,main,properNames);
  console.log('LOCALIZATION_CONTROLS_SCAN '+JSON.stringify({files:appFiles.length,keys:controls.size,missing:gaps}));
  assert.deepEqual(gaps,[],'Missing menu/control/intent translations');
});
test('release localization: report dynamic strings for manual review',()=>{
  const candidates=[];
  const rawPattern=/(?:\breturn|\b(?:message|status|error|errorMessage|statusMessage|notice|feedback|warning|actionMessage|navigationFeedback)\s*=)\s*"[^"\n]*(?:[áéíóúñ¿¡]|\b(?:No se|No hay|Se ha|No puedes|No tienes|El archivo|La biblioteca|No fue|No es|Se han)\b)/;
  for(const file of [...appFiles,...extensionFiles]){
    const lines=fs.readFileSync(file,'utf8').split('\n');
    for(let i=0;i<lines.length;i++){
      const l=lines[i].trim();
      if(rawPattern.test(l)&&!l.startsWith('//'))candidates.push({file:path.relative(root,file),line:i+1,text:l.slice(0,250)});
    }
  }
  console.log('LOCALIZATION_DYNAMIC_REVIEW '+JSON.stringify({count:candidates.length,candidates}));
  // A lexical match can be an internal key, metadata, or real UI copy.
  // This inventory requires manual triage; it is not a translation-quality certificate.
  assert.ok(appFiles.length>100 && extensionFiles.length>0);
});

test('release localization: audit interpolated SwiftUI controls and labels',()=>{
  const candidates=[];
  // SwiftUI interpolation may produce %lld, %@ or a formatted placeholder
  // depending on the expression. Inventory the actual source for review rather
  // than guessing an equivalent .strings key.
  const pattern=/\b(?:Text|Button|Label|Section|NavigationLink|Menu|Toggle|Picker|navigationTitle|accessibilityLabel|accessibilityValue|accessibilityHint|alert|confirmationDialog)\s*\([^"\n]*"[^"\n]*\\\(/;
  for(const file of appFiles){
    const lines=fs.readFileSync(file,'utf8').split('\n');
    for(let i=0;i<lines.length;i++){
      const l=lines[i].trim();
      if(pattern.test(l)&&!l.startsWith('//'))candidates.push({file:path.relative(root,file),line:i+1,text:l.slice(0,250)});
    }
  }
  console.log('LOCALIZATION_INTERPOLATION_REVIEW '+JSON.stringify({count:candidates.length,candidates}));
  const read=name=>fs.readFileSync(path.join(source,name),'utf8');
  const music=read('NativeMyMusic.swift'), reader=read('NativeTifloLector.swift'), account=read('NativeAcoustIDAccount.swift');
  for(const key of ['Reproducción aleatoria: %@','Repetición: %@','Temporizador: %d segundos restantes','Eliminar carpeta %@','Reproducir lista %@','Eliminar lista %@','Reproducir carpeta inteligente %@','Eliminar carpeta inteligente %@'])
    assert.ok(music.includes('MusicLocalized.format("'+key+'"'),key);
  for(const key of ['%d documentos seleccionados','Eliminar definitivamente %d documentos','Eliminar definitivamente %@','Vas a eliminar «%@». Esta operación no se puede deshacer.','Ir a pista %d, %d por ciento','Página. %@','Referencia. %@','Nivel %d. %@'])
    assert.ok(reader.includes('MusicLocalized.format("'+key+'"'),key);
  assert.match(account, /@State private var message: LocalizedStringKey\?/);
  assert.match(account, /if let message \{ Text\(message\)\.accessibilityAddTraits/);
});


test('localization simulator project supplies bundle versions for both application and share extension',()=>{
  const spec=fs.readFileSync(path.join(root,'localization-audit-project.yml'),'utf8');
  assert.match(spec,/^settings:\n  base:\n    MARKETING_VERSION: "[0-9.]+?"\n    CURRENT_PROJECT_VERSION: "[0-9]+"$/m);
  for(const dir of [source,share]){
    const plist=fs.readFileSync(path.join(dir,'Info.plist'),'utf8');
    assert.match(plist,/<key>CFBundleVersion<\/key><string>\$\(CURRENT_PROJECT_VERSION\)<\/string>/);
    assert.match(plist,/<key>CFBundleShortVersionString<\/key><string>\$\(MARKETING_VERSION\)<\/string>/);
  }
});

test('release localization: cinema directory fields and dynamic YouTube announcements are localized',()=>{
  const cinema=fs.readFileSync(path.join(source,'NativeAccessibleCinema.swift'),'utf8');
  const player=fs.readFileSync(path.join(source,'NativeYouTubePlayer.swift'),'utf8');
  const directory=cinema.split('static let sources: [AccessibleCinemaSource] = [')[1].split('\n    ]')[0];
  const fields=[...directory.matchAll(/\b(?:access|description|geographicNotice): "((?:\\.|[^"\\])*)"/g)]
    .map(m=>m[1]).filter(Boolean);
  // 26 approved catalogue entries, each declaring three access/description/territory fields.
  // Removing the isolated RTVE title removed two non-empty localized fields.
  assert.equal([...directory.matchAll(/\.init\(id: "[^"]+"/g)].length,26);
  assert.equal([...directory.matchAll(/\b(?:access|description|geographicNotice): "((?:\\.|[^"\\])*)"/g)].length,78);
  assert.equal(fields.length,53);
  for(const [lang,catalog] of main)for(const key of fields)assert.ok(catalog.has(key),lang+': '+key);
  assert.match(cinema, /\[MusicLocalized\.message\(source\.name\), MusicLocalized\.message\(source\.description\), source\.detail\]/);
  assert.equal((cinema.match(/Link\(MusicLocalized\.format\("Abrir plataforma original: %@", MusicLocalized\.message\(source\.name\)\)/g)||[]).length,2);
  assert.match(player, /speak\(MusicLocalized\.format\("Siguiente vídeo de la lista: %@\.", currentVideo\.title\)\)/);
  assert.match(player, /speak\(MusicLocalized\.format\("Posición: %d por ciento\.", next\)\)/);
  assert.doesNotMatch(player, /\bspeak\("/);
});

test('podcast feed results and resource announcements use the app language, and long podcast times use hours',()=>{
  const podcast=fs.readFileSync(path.join(source,'NativePodcasts.swift'),'utf8');
  const resources=fs.readFileSync(path.join(source,'NativeScreens.swift'),'utf8');
  for(const key of ["Consultando episodios.","Este canal no tiene episodios de audio compatibles.","Sin episodios nuevos desde la consulta anterior.","Episodios nuevos desde la consulta anterior: %d.","No se pudieron consultar los episodios de este canal."]){
    assert.ok(podcast.includes('MusicLocalized.message("'+key+'")')||podcast.includes('MusicLocalized.format("'+key+'"'),key);
    for(const [lang,d] of main)assert.ok(d.has(key),lang+': '+key);
  }
  assert.match(podcast,/private func clock\(_ value: Double\) -> String \{\s+NativeYouTubeTime.clock\(value\)/);
  assert.match(podcast,/\.accessibilityValue\(MusicLocalized.format\("%@ de %@", NativeYouTubeTime.spoken\(player.seconds\), NativeYouTubeTime.spoken\(player.duration\)\)\)/);
  assert.match(resources,/announce\(MusicLocalized.message\(added \? "Añadido a Favoritos" : "Eliminado de Favoritos"\)\)/);
});


test('music empty playback labels follow the chosen language and elapsed time uses localized clock units',()=>{
  const apple=fs.readFileSync(path.join(source,'NativeAppleMusic.swift'),'utf8');
  const audius=fs.readFileSync(path.join(source,'NativeAudiusMusic.swift'),'utf8');
  const music=fs.readFileSync(path.join(source,'NativeMyMusic.swift'),'utf8');
  assert.ok(apple.includes('music.currentTitle.isEmpty ? MusicLocalized.message("Ninguna canción en reproducción") : music.currentTitle'));
  assert.ok(audius.includes('player.title.isEmpty ? MusicLocalized.message("Ninguna canción en reproducción") : player.title'));
  assert.ok(music.includes('MusicLocalized.format("Tiempo: %@ de %@", NativeYouTubeTime.clock(player.position), NativeYouTubeTime.clock(player.duration))'));
  assert.ok(music.includes('NativeYouTubeTime.spoken(player.position), NativeYouTubeTime.spoken(player.duration)'));
  assert.ok(!music.includes('MusicLocalized.format("Posición: %d de %d segundos"'));
  for(const [lang,catalog] of main)for(const key of ['Ninguna canción en reproducción','Tiempo: %@ de %@'])assert.ok(catalog.has(key),lang+': '+key);
});
