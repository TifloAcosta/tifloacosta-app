import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const root = new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/', import.meta.url);
const read = name => readFileSync(new URL(name, root), 'utf8');
const theme = read('NativeBrandTheme.kt');
const activity = read('NativePrototypeActivity.kt');
const settings = read('NativeSecondaryScreens.kt');
const strings = read('NativeUiText.kt');

function palette(name) {
  const block = theme.match(new RegExp('private val ' + name + ' = BrandPalette\\(([\\s\\S]*?)\\n\\)'));
  assert.ok(block, name);
  return Object.fromEntries([...block[1].matchAll(/(\w+) = Color\(0xFF([0-9A-F]{6})\)/g)]
    .map(([, role, hex]) => [role, hex]));
}
function luminance(hex) {
  const linear = hex.match(/../g).map(pair => {
    const s = parseInt(pair,16)/255;
    return s <= 0.04045 ? s/12.92 : ((s+0.055)/1.055)**2.4;
  });
  return 0.2126*linear[0]+0.7152*linear[1]+0.0722*linear[2];
}
function ratio(a,b) {
  const x = luminance(a), y = luminance(b);
  return (Math.max(x,y)+0.05)/(Math.min(x,y)+0.05);
}
test('native brand palette matches the agreed iOS color tokens', () => {
  assert.equal(palette('regularLight').action,'A61B1B');
  assert.equal(palette('regularLight').canvas,'FFFFFF');
  assert.equal(palette('regularLight').raised,'FFF4F4');
  assert.equal(palette('regularDark').canvas,'0B0B0B');
  assert.equal(palette('regularDark').surface,'151010');
  assert.equal(palette('regularDark').raised,'201414');
  assert.equal(palette('regularDark').action,'FF9D9D');
  assert.equal(palette('contrastLight').canvas,'FFFFFF');
  assert.equal(palette('contrastDark').canvas,'000000');
  assert.match(theme,/brandDeep = Color\(0xFF7F1414\)/);
});
test('all four brand palettes have sufficient text, action and functional outline contrast', () => {
  for (const name of ['regularLight','regularDark','contrastLight','contrastDark']) {
    const p = palette(name);
    for(const bg of ['canvas','surface','raised','selector']) {
      for(const fg of ['text','secondaryText','action']) {
        assert.ok(ratio(p[fg],p[bg])>=4.5, name+' '+fg+' / '+bg);
      }
      assert.ok(ratio(p.outline,p[bg])>=3, name+' functional outline / '+bg);
    }
    assert.ok(ratio(p.action,p.onAction)>=4.5,name+' filled action');
  }
});
test('the integrated native root uses live brand preferences, both legacy profiles and explicit high contrast', () => {
  assert.match(activity,/nativeBrandColorScheme\(selectedTheme, systemDark\)/);
  assert.match(activity,/MaterialTheme\(colorScheme = brandColors, typography = nativeVisualTypography\(selectedVisual\)\)/);
  assert.doesNotMatch(activity,/darkColorScheme\(|lightColorScheme\(/);
  assert.match(activity,/SideEffect \{ applyBrandSystemBars/);
  assert.match(theme,/"dark", "contrast-dark" -> true/);
  assert.match(theme,/"light", "contrast-light" -> false/);
  for(const key of ['contrast-light','contrast-dark']) assert.ok(settings.includes('"'+key+'"'));
  for(const key of ['contrastLight','contrastDark']) {
    assert.equal([...strings.matchAll(new RegExp('"'+key+'" to ', 'g'))].length,6);
  }
  for(const role of ['primary','secondary','tertiary','background','surface','surfaceVariant','surfaceContainer','outline','error','inverseSurface']) {
    assert.match(theme,new RegExp('\\b'+role+' = '));
  }
});
test('home keeps the eleven existing destinations in iOS order', () => {
  const start = activity.indexOf('if (section == PrototypeNavigation.HOME) {\n                Text(');
  assert.ok(start>=0);
  const home=activity.slice(start,activity.indexOf('            } else {\n                Row(',start));
  const order=['PrototypeNavigation.NEWS','PrototypeNavigation.RESOURCES','PrototypeNavigation.READER','PrototypeNavigation.MUSIC','PrototypeNavigation.CINEMA','NativeDestinations.NEW_CONTENT','NativeDestinations.DOWNLOADS','NativeDestinations.FAVORITES','PrototypeNavigation.VIDEOS','NativeDestinations.PODCAST','NativeDestinations.SETTINGS'];
  let previous=-1;
  for(const destination of order) {
    const next=home.indexOf('section = '+destination);
    assert.ok(next>previous,'Wrong or missing destination: '+destination);
    previous=next;
  }
  assert.match(home,/value = homeSearchText/);
  assert.match(home,/KeyboardActions\(onSearch = \{ submitHomeSearch\(\) \}\)/);
  assert.match(activity,/fun submitHomeSearch\(\) \{[\s\S]*?searchInitialText = term[\s\S]*?section = NativeDestinations.SEARCH/);
  assert.ok(home.indexOf('section = NativeDestinations.GUIDE') < home.indexOf('section = PrototypeNavigation.NEWS'));
  assert.ok(home.includes('section = NativeDestinations.GUIDE'));
});

test('native section navigation uses eleven stable clickable rows, a separate guide and search action', () => {
  const component = read('NativeHomeDestinationRow.kt');
  const start = activity.indexOf('if (section == PrototypeNavigation.HOME) {\n                Text(');
  const home = activity.slice(start, activity.indexOf('            } else {\n                Row(', start));
  const menuStart = home.indexOf('// The section menu is navigation');
  assert.ok(menuStart > 0);
  const introductory = home.slice(0,menuStart);
  const menu = home.slice(menuStart);
  assert.equal((menu.match(/NativeHomeDestinationRow\(/g)||[]).length,11);
  assert.equal((menu.match(/NativeHomeMenuDivider\(/g)||[]).length,10);
  assert.equal((introductory.match(/NativeHomeDestinationRow\(/g)||[]).length,1);
  assert.match(introductory,/NativeHomeDestinationRow\(NativeUsageGuideStrings.get\(language, "guide"\)\)/);
  assert.match(introductory,/NativeHomeAdjustableStrings.get\(language, "sections"\)/);
  assert.equal((home.match(/\bButton\(onClick/g)||[]).length,1);
  assert.match(home,/\.verticalScroll\(rememberScrollState\(\)\)/);
  assert.match(component,/\.clickable\(role = Role.Button, onClick = onClick\)/);
  assert.match(component,/\.heightIn\(min = 48\.dp\)/);
  assert.match(component,/Text\(label, modifier = Modifier.weight\(1f\)/);
  assert.match(component,/Canvas\(Modifier.size\(12.dp\)\)/);
});

test('decorative destination markers retain the fixed institutional red in both themes, like iOS', () => {
  const component = read('NativeHomeDestinationRow.kt');
  const iosPalette = readFileSync(new URL('../ios-app-native/Sources/TifloVisual.swift', import.meta.url), 'utf8');
  const iosHome = readFileSync(new URL('../ios-app-native/Sources/NativeScreens.swift', import.meta.url), 'utf8');
  assert.match(iosPalette,/static let brandRed = Color\(red: 166\.0 \/ 255\.0, green: 27\.0 \/ 255\.0, blue: 27\.0 \/ 255\.0\)/);
  assert.ok((iosHome.match(/\.fill\(TifloVisual\.brandRed\)/g)||[]).length >= 2);
  assert.match(theme,/internal val nativeBrandDecoration = Color\(0xFFA61B1B\)/);
  assert.match(component,/Box\(Modifier\.width\(4\.dp\)\.height\(28\.dp\)\.background\(nativeBrandDecoration, RoundedCornerShape\(2\.dp\)\)\)/);
  assert.doesNotMatch(component,/\.background\(colors\.primary, RoundedCornerShape\(2\.dp\)\)/);
  // Do not lower functional action contrast to make a decorative marker red.
  assert.equal(palette('regularDark').action,'FF9D9D');
  assert.match(component,/style = MaterialTheme\.typography\.bodyLarge, color = colors\.onSurface/);
  assert.match(component,/\.clickable\(role = Role\.Button, onClick = onClick\)/);
});
