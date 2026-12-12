import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
const root=new URL('../Sources/',import.meta.url);
// The shared representation and command menus are not independent selectors.
const allowed=new Map([
 ['NativeScreens.swift',[/^Menu \{$/]],
 ['NativeMyMusic.swift',[/^Menu\(MusicLocalized\.format\("Acciones de %@"/]],
 ['NativeRadioBrowser.swift',[/^Menu\(MusicLocalized\.format\("Añadir %@ a una lista"/]],
 ['ReaderNeuralCatalogScreen.swift',[/^Menu \{$/]]
]);
test('all Swift source files are checked for independent raw pickers and menus',()=>{
 const files=readdirSync(root).filter(name=>name.endsWith('.swift'));
 assert.ok(files.length>100,'Expected native source inventory');
 const unreviewed=[];
 for(const file of files) {
  const lines=readFileSync(new URL(file,root),'utf8').split('\n');
  for(const [index,raw] of lines.entries()) {
   const line=raw.trim();
   if(line.startsWith('//') || !/\b(Picker|Menu)\s*[(\{]/.test(line))continue;
   if(!(allowed.get(file)||[]).some(pattern=>pattern.test(line)))unreviewed.push(file+':'+(index+1)+' '+line);
  }
 }
 assert.deepEqual(unreviewed,[],'Unreviewed raw selectors or action menus');
});
