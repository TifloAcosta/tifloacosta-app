import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = f => readFileSync(new URL('../Sources/'+f,import.meta.url),'utf8');

test('smart folder criteria follow the global accessible menu style without resetting values',()=>{
 const s=read('NativeMyMusic.swift');
 assert.match(s,/NativeChoiceMenu\(title: "Criterio de carpeta inteligente"/);
 assert.match(s,/MusicSmartRuleKind\.allCases\.firstIndex\(of: selectedSmartRule\)/);
 assert.match(s,/guard MusicSmartRuleKind\.allCases\.indices\.contains\(index\) else \{ return \}/);
 assert.doesNotMatch(s,/Picker\("Criterio de carpeta inteligente"/);
});

test('native caption choice preserves track indices and only allows disabling when the media group permits it',()=>{
 const s=read('NativeAccessibleCinema.swift');
 assert.match(s,/NativeChoiceMenu\(title: "Subtítulos", choices: labels/);
 assert.match(s,/let showsUnselected = !includesOff && selection == -1/);
 assert.match(s,/let track = index - offset/);
 assert.match(s,/if track == -1 && includesOff \{ selection = -1 \}/);
 assert.match(s,/else if group\.options\.indices\.contains\(track\) \{ selection = track \}/);
 assert.doesNotMatch(s,/Picker\("Subtítulos"/);
});

test('store updates require a verified transaction for the intended public app',()=>{
 const s=read('NativeOwnUpdatesNotifications.swift');
 assert.match(s,/private let appID = 6820517829/);
 assert.match(s,/transaction\.environment == \.production/);
 assert.match(s,/transaction\.bundleID == "com\.tifloacosta\.app"/);
 assert.match(s,/transaction\.appID == UInt64\(appID\)/);
});
