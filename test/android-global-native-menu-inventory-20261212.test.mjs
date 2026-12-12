import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
const root=new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/',import.meta.url);
const allowed=new Map([
 ['NativeReaderSettings.kt',[/^if \(!paged\) DropdownMenu\(/]],
 ['NativeMediaAndDownloads.kt',[/^DropdownMenu\(expanded = sleepMenu,/]],
 ['ReaderNeuralCatalogScreen.kt',[/^DropdownMenu\(expanded=expanded,/]],
 ['NativeSecondaryScreens.kt',[/^androidx\.compose\.material3\.RadioButton\(selected=adjustable==value,/]],
 ['NativeRadioScreen.kt',[/^item \{ FilterChip\(selected = onlyFavorites,/]]
]);
test('all Kotlin source files are checked for independent raw dropdowns and choice controls',()=>{
 const files=readdirSync(root).filter(name=>name.endsWith('.kt'));
 assert.ok(files.length>100,'Expected native source inventory');
 const unreviewed=[];
 for(const file of files){
  const lines=readFileSync(new URL(file,root),'utf8').split('\n');
  for(const [index,raw] of lines.entries()){
   const line=raw.trim();
   if(line.startsWith('//') || !/\b(DropdownMenu|ExposedDropdownMenu|RadioButton|SingleChoiceSegmentedButtonRow|SegmentedButton|FilterChip)\s*[(\{]/.test(line))continue;
   if(!(allowed.get(file)||[]).some(pattern=>pattern.test(line)))unreviewed.push(file+':'+(index+1)+' '+line);
  }
 }
 assert.deepEqual(unreviewed,[],'Unreviewed raw selectors or command controls');
});
