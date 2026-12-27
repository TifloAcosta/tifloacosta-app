import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createHash } from 'node:crypto';
const root = new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/', import.meta.url);
const read = name => readFileSync(new URL(name, root), 'utf8');
const screens = read('NativeSupportScreens.kt');
const nav = read('NativeSecondaryScreens.kt');
const strings = read('NativeSupportText.kt');

test('contact includes verified iOS contact links and book editions, with explicit accessible share actions',()=>{
    const contact = screens.slice(screens.indexOf('internal fun NativeContactScreen'),screens.indexOf('private fun NativeBookScreen'));
    const order=['t("about")','onClick = onBook','wa.me/34603516398','mailto:$SUPPORT_EMAIL','https://x.com/TifloAcosta','https://www.youtube.com/@tifloacosta','https://www.instagram.com/tifloacosta/','https://www.facebook.com/profile.php?id=61586738581998','https://facebook.com/tony.acostaacosta','https://tifloacosta.com'];
    let prior=-1;
    for(const entry of order){const i=contact.indexOf(entry);assert.ok(i>prior,entry);prior=i;}
    assert.match(screens,/CustomAccessibilityAction\(NativeSupportText.get\(language, "shareLink"\)\)/);
    assert.match(screens,/Intent.createChooser\(send, subject\)/);
    assert.match(screens,/Intent.ACTION_SENDTO/);
    assert.match(screens,/9798185909218&i=stripbooks/);
    assert.match(screens,/La\+vida\+vista\+desde\+donde\+estoy\+Tony\+Acosta&i=digital-text/);
    const cover=readFileSync(new URL('../android-native-prototype/app/src/main/res/drawable-nodpi/tiflo_book_cover.jpg',import.meta.url));
    assert.equal(createHash('sha1').update('blob '+cover.length+'\0').update(cover).digest('hex'),'ff0914e6fbc6d80d46ecf85437d6a3b3487b2bfe');
    assert.match(screens,/painterResource\(R.drawable.tiflo_book_cover\), contentDescription = t\("cover"\)/);
});

test('book and report use independent native screens and preserve parent scroll and back route',()=>{
    assert.match(nav,/else if \(route == "book" \|\| route == "report"\) supportRoute = route\s*else \{[\s\S]*?settingsDetails = route/);
    const open = nav.slice(nav.indexOf('fun openDetails('),nav.indexOf('fun closeSupport('));
    assert.match(open,/if \(route == "inbox"\) onOpenInbox\(\)/);
    assert.match(nav,/val settingsRootScroll = rememberScrollState\(\)/);
    assert.match(nav,/if \(settingsDetails.isEmpty\(\)\) settingsRootScroll else settingsDetailScroll/);
    assert.match(nav,/fun closeSupport\(\) \{ supportRoute = "" \}/);
    assert.match(nav,/NativeSupportPage\(supportRoute, catalog, onBack = ::closeSupport\)/);
    assert.match(nav,/"contact" -> NativeContactScreen \{ onDetails\("book"\) \}/);
    assert.match(nav,/"accessibility" -> NativeAccessibilityScreen \{ onDetails\("report"\) \}/);
    assert.match(nav,/"privacy" -> NativePrivacyScreen \{ onDetails\("report"\) \}/);
    assert.match(screens,/BackHandler \{ onBack\(\) \}/);
    assert.match(screens,/\.windowInsetsPadding\(WindowInsets.safeDrawing\)/);
    assert.match(screens,/Modifier.semantics \{ heading\(\) \}/);
    assert.doesNotMatch(screens,/WebView|onOpenLegacy/);
});

test('diagnostic report is local and optional, all export actions require text and explicit action',()=>{
    const report=screens.slice(screens.indexOf('private fun NativeAccessibilityReportScreen'));
    assert.match(report,/var includeDiagnostics by remember \{ mutableStateOf\(false\) \}/);
    assert.match(report,/if \(includeDiagnostics\) diagnostics\(context, language, catalog\) else null/);
    assert.match(report,/val canSend = detail.isNotBlank\(\)/);
    assert.equal((report.match(/enabled = canSend/g)||[]).length,4);
    assert.match(report,/if \(preview && canSend\) SelectionContainer \{ Text\(report\) \}/);
    assert.match(report,/onClick = \{\s*notice = if \(supportMail\(context, t\("reportSubject"\), report\)\)/);
    assert.match(report,/onClick = \{\s*notice = if \(supportShare\(context, report, t\("reportSubject"\)\)/);
    assert.match(report,/clipboard.setPrimaryClip\(clip\)/);
    assert.match(report,/android.content.extra.IS_SENSITIVE/);
    assert.doesNotMatch(report,/rememberSaveable|SharedPreferences|LaunchedEffect|URL\(|Http|File\(/);
    const diagnostic=screens.slice(screens.indexOf('private fun diagnostics'),screens.indexOf('private fun NativeAccessibilityReportScreen'));
    assert.match(diagnostic,/isTouchExplorationEnabled/);
    assert.doesNotMatch(diagnostic,/getEnabledAccessibilityServiceList|Build\.SERIAL|ANDROID_ID|catalog\.(?:resources|videos|news)\.(?!size)/);
    const format=read('NativeSupportReportLogic.kt');
    assert.match(format,/if \(!diagnostic.isNullOrBlank\(\)\)/);
    assert.match(screens,/Uri.encode\(subject\).*Uri.encode\(body.orEmpty\(\)\)/);
});

test('privacy and accessibility match Android behavior; all new labels have six languages',()=>{
    assert.match(screens,/SupportLink\(old\("fullPolicy"\), PRIVACY_URL/);
    assert.match(screens,/https:\/\/tifloacosta.com\/privacidad\//);
    assert.match(screens,/Text\(t\("privacyBackup"\)\)/);
    assert.match(strings,/Los avisos de Mis fuentes se gestionan por separado/);
    assert.match(screens,/ReaderCompactChoice\(t\("section"\), categories, category\)/);
    assert.match(screens,/role = Role.Checkbox/);
    const rows=[...strings.matchAll(/"([^"]+)" to listOf\(([^\n]+)\)/g)];
    assert.ok(rows.length>=40);
    for(const [,key,values] of rows) assert.equal((values.match(/"[^"]*"/g)||[]).length,6,key);
    assert.match(strings,/listOf\("es","en","fr","de","it","pt"\)/);
});

