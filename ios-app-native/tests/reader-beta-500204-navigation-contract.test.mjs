import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
const source = name => readFileSync(new URL("../Sources/"+name,import.meta.url),"utf8");
test("catalog root presents engine buttons; engine-specific language and voice controls live in detail",()=>{
 const catalog=source("ReaderNeuralCatalogScreen.swift");
 const root=catalog.slice(catalog.indexOf("struct ReaderNeuralCatalogScreen: View"),catalog.indexOf("private struct ReaderNeuralEngineScreen: View"));
 assert.match(root,/ForEach\(catalog.engines\)/);
 assert.match(root,/tiflo\.reader\.neural\.engine\./);
 assert.match(root,/navigationDestination\(item: \$selectedEngineID\)/);
 assert.doesNotMatch(root,/ForEach\(voices\)/);
 const detail=catalog.slice(catalog.indexOf("private struct ReaderNeuralEngineScreen: View"));
 assert.match(detail,/catalog\.voices\.filter\s*\{ \$0\.engine == engine\.id \}/);
 assert.match(detail,/catalog\.filtered\(filter\)\.filter\s*\{ \$0\.engine == engine\.id \}/);
 assert.match(detail,/ForEach\(voices\)/);
});
test("music only exposes its explicit local-library search in that section",()=>{
 const music=source("NativeMyMusic.swift");
 const section=music.slice(music.indexOf("private var musicLibrarySection"),music.indexOf("private var musicAlbumsSection"));
 assert.match(section,/Buscar en mi biblioteca/);
 assert.match(section,/tiflo\.music\.library\.search/);
 assert.doesNotMatch(music,/\.searchable\(text: \$searchText/);
 assert.match(music,/library\.files\.filter/);
});
