import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read=f=>readFileSync(new URL('../Sources/'+f,import.meta.url),'utf8');

test('stable value adapter preserves unavailable choices without automatic mutation',()=>{
 const s=read('NativeScreens.swift');
 assert.match(s,/struct NativeValueChoiceMenu<Value: Equatable>/);
 assert.match(s,/let missing = !values.contains\(selection\)/);
 assert.match(s,/guard values.indices.contains\(target\) else \{ return \}/);
 assert.match(s,/selection = values\[target\]/);
 assert.match(s,/\.disabled\(values.isEmpty \|\| labels.count != values.count\)/);
});
test('radio filters, external voice settings and backup frequency use the common menu',()=>{
 const radio=read('NativeRadioBrowser.swift'), voice=read('NativeReaderExternalVoiceCredentials.swift'), backup=read('NativeBackupManagementScreen.swift');
 for(const name of ['País','Idioma','Estilo'])assert.ok(radio.includes('NativeValueChoiceMenu(title: "'+name+'"'));
 for(const name of ['Idioma Phonon','Voz Phonon','Voz Gemini'])assert.ok(voice.includes('NativeValueChoiceMenu(title: "'+name+'"'));
 assert.ok(backup.includes('NativeValueChoiceMenu(title: "Periodicidad"'));
 assert.match(radio,/values: \[""\] \+ RadioFilterOption.countries.map\(\\\.id\)/);
 assert.match(voice,/selection: \$phononLanguage\)\s+\.onChange\(of: phononLanguage\)/);
 assert.match(backup,/selection: \$frequency\)/);
});


test('document translation uses shared menu with stable language codes and stays disabled during translation', () => {
 const source = read('NativeReaderDocumentTranslation.swift');
 assert.match(source, /NativeValueChoiceMenu\(title: "Idioma de destino",\s*values: \["es", "en", "fr", "pt", "it", "de"\]/);
 assert.match(source, /selection: \$targetLanguage\)\s*\.disabled\(isTranslating\)/);
 assert.match(source, /target: Locale.Language\(identifier: targetLanguage\)/);
 assert.doesNotMatch(source, /Picker\("Idioma de destino"/);
});

test('Audiocinemateca type, language and genre follow global menu style with existing filter values', () => {
 const source = read('NativeAudiocinematecaBrowser.swift');
 assert.match(source, /NativeValueChoiceMenu\(title: "Tipo de contenido",[\s\S]*?selection: \$kind\)/);
 assert.match(source, /supportedLanguages: \[AccessibleCinemaLanguage\] = \[\.all, \.spain, \.latino\]/);
 assert.match(source, /NativeValueChoiceMenu\(title: "Idioma", values: supportedLanguages,[\s\S]*?selection: \$language\)/);
 assert.match(source, /NativeValueChoiceMenu\(title: "Género", values: \[""\] \+ genres,[\s\S]*?selection: \$genre\)/);
 for (const field of ['kind','language','genre']) assert.ok(source.includes('.onChange(of: '+field+') { _, _ in limit = 100 }'));
 assert.doesNotMatch(source, /Picker\(/);
});
