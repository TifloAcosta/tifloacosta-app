import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const source = name => readFileSync(new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/' + name + '.kt', import.meta.url), 'utf8');

test('music presets use the existing accessible selector and only change the draft before saving', () => {
    const transport = source('NativeMusicTransport');
    const dialog = transport.slice(transport.indexOf('internal fun NativeMusicEqDialog'), transport.indexOf('/** Position within'));
    assert.match(dialog, /ReaderCompactChoice\(NativeMusicPresets\.label\(language\)/);
    assert.match(dialog, /NativeMusicPresets\.matchingIndex\(values\)/);
    assert.match(dialog, /NativeMusicPresets\.presets\.getOrNull\(index\)\?\.let \{ values = it\.gains \}/);
    assert.equal((dialog.match(/NativeMusicEqualizer\.write\(/g) || []).length, 1);
    assert.match(dialog, /confirmButton[\s\S]*NativeMusicEqualizer\.write\(context, profile, values\)/);
});
test('owned cinema files participate in ordinary history; transient picker documents do not', () => {
    const service = source('NativeStreamPlaybackService');
    const saved = source('NativeCinemaSaved');
    const personal = source('NativeCinemaPersonal');
    const screen = source('NativeCinemaScreen');
    assert.match(service, /if \(localVideo == null \|\| NativeCinemaPersonalHistory\.isReference\(url\)\) NativeCinemaSaved\.allow\(url\)/);
    assert.match(service, /NativeCinemaSaved\.resume\(this,url,NativeCinemaPersonal\.position\(this,url\.removePrefix\("personal-cinema:"\)\)\)/);
    assert.match(service, /current\.url\.startsWith\("personal-document:"\)\) \{[^}]*return/);
    assert.match(service, /NativeCinemaPersonal\.savePosition[\s\S]*NativeCinemaSaved\.record\(applicationContext,current\.url,current\.title,current\.position,current\.duration,null\)/);
    assert.match(saved, /NativeCinemaPersonalHistory\.isReference\(reference\)\s*->\s*NativeCinemaPersonalHistory\.SOURCE/);
    assert.match(screen, /entry\.source == NativeCinemaPersonalHistory\.SOURCE[\s\S]*NativeCinemaPersonalHistory\.findId[\s\S]*NativeStreamPlaybackService\.startPersonalCinema/);
    assert.match(personal, /if\(owned\.delete\(\)\)[\s\S]*NativeCinemaSaved\.remove\(c,false,NativeCinemaSaved\.key\(NativeCinemaPersonalHistory\.reference\(id\)\)\)/);
});
