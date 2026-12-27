import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const path='../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/';
const read=name=>readFileSync(new URL(path+name,import.meta.url),'utf8');

test('editorial news exposes search and My feeds before the reading list',()=>{
 const s=read('NativeEditorialNewsScreen.kt');
 assert.ok(s.indexOf('OutlinedTextField(query,')<s.indexOf('Text(t("readings")'));
 assert.ok(s.indexOf('NativeHomeDestinationRow(NativePersonalNewsText.get(language,"title")')<s.indexOf('Text(t("readings")'));
 assert.match(s,/NativeHomeDestinationRow\(t\("activity"\)\) \{ page="activity" \}/);
 assert.doesNotMatch(s,/page="activity"; visibleCount=10/);
 assert.match(s,/Text\(t\("results"\),[\s\S]*?heading\(\)/);
});
test('news row offers explicit read and supported translation with confirmation before model use',()=>{
 const s=read('NativeEditorialNewsScreen.kt'), logic=read('NativeEditorialNewsLogic.kt');
 assert.match(s,/CustomAccessibilityAction\(t\("read"\)\) \{ openArticle\(entry\); true \}/);
 assert.match(s,/if\(NativeEditorialNewsLogic.canTranslate\(entry,language\)\)\s*add\(CustomAccessibilityAction\(t\("translate"\)\)/);
 assert.match(s,/openArticle\(entry\); confirmTranslation = true; true/);
 assert.match(s,/if\(confirmTranslation\) AlertDialog[\s\S]*?t\("translationNotice"\)[\s\S]*?confirmTranslation=false; translateRequested=true/);
 assert.match(logic,/body\(item\)\.length in 1\.\.60_000/);
 assert.match(s,/NativeReaderTranslation.translate\(body,item.language,language\)/);
});
test('personal sources are directly selectable without opening management, and reading preserves list position',()=>{
 const s=read('NativePersonalNewsScreen.kt');
 assert.match(s,/val enabledSources = sources.filter \{ it.enabled \}/);
 assert.match(s,/ReaderCompactChoice\(label\("sourceFilter"\),[\s\S]*?sourceFilter = enabledSources.getOrNull\(it-1\)\?\.url/);
 assert.match(s,/state = when \{ selectedArticle != null -> articleListState; manage -> managementListState; else -> articleListRootState \}/);
 assert.match(s,/if \(sources.isEmpty\(\)\) "add" else "manage"/);
});
test('resource browsing keeps root, parent folder and activity scroll separately while reading',()=>{
 const s=read('NativeResourcesScreen.kt'), logic=read('NativeResourceLogic.kt');
 assert.match(s,/val folderStates = rememberSaveableStateHolder\(\)/);
 assert.match(s,/folderStates.SaveableStateProvider\(NativeResourceLogic.folderStateKey\(category,path\)\)/);
 assert.match(s,/folderStates.removeState\(NativeResourceLogic.folderStateKey\(category,path\)\)/);
 assert.match(s,/if\(path.isEmpty\(\)\) browseState else rememberLazyListState\(\)/);
 assert.match(logic,/part.length.*part/);
 assert.match(s,/Text\(if\(searching\) t\("searchResults"\)/);
});
