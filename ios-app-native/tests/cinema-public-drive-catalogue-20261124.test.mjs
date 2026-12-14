import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const read = f => readFileSync(new URL('../Sources/' + f, import.meta.url), 'utf8');
const settings = read('Info.plist');
const publicDrive = read('NativeCinemaPublicDrive.swift');
const publisher = read('NativeCinemaPublishedDriveBrowser.swift');
const player = read('NativeAccessibleCinemaLibrary.swift');
const loader = read('NativeCinemaDriveResourceLoader.swift');
const home = read('NativeAccessibleCinema.swift');

test('Audesc Spain/Latino public roots are source-approved and public mode is gated', () => {
  assert.match(settings, /<key>TifloCinemaAudescSpainFolderID<\/key><string>[A-Za-z0-9_-]{20,}<\/string>/);
  assert.match(settings, /<key>TifloCinemaAudescLatinoFolderID<\/key><string>[A-Za-z0-9_-]{20,}<\/string>/);
  assert.match(settings, /<key>TifloCinemaPublicDriveAPIKey<\/key><string><\/string>/);
  assert.match(publicDrive, /static var configuredKey: String\?/);
  assert.match(publicDrive, /key\.hasPrefix\("AIza"\)/);
  assert.match(home, /NativeCinemaPublicDrive\.configuredKey != nil/);
  const provider = home.slice(home.indexOf('private struct NativeCinemaProviderScreen: View'));
  assert.match(provider, /NavigationLink\("Explorar catálogo audiodescrito"\)\s*\{\s*NativeCinemaProviderIndexScreen\(/);
  assert.match(provider, /NavigationLink\("Explorar carpeta de Google Drive"\)\s*\{\s*NativeCinemaPublishedDriveBrowser\(/);
  assert.doesNotMatch(provider, /NativeCinemaDriveBrowser\(/);
  assert.match(provider, /NativeCinemaPublicDrive\.originalFolderURL\(/);
});

test('only the two Audesc public catalogues remain in the directory', () => {
  assert.match(home, /NativeCinemaPublishedDriveBrowser/);
  assert.doesNotMatch(home, /foal-films|foal-game-of-thrones|id: "foal"|bit\.ly/);
});

test('public directory is read-only, does not mix OAuth, and supports pagination and resource keys', () => {
  assert.match(publicDrive, /func listFolder\(/);
  assert.match(publicDrive, /nextPageToken,incompleteSearch,files\(id,name,mimeType,size,resourceKey,shortcutDetails\(targetId,targetMimeType,targetResourceKey\)\)/);
  assert.match(publicDrive, /pageSize: Int = 100/);
  assert.match(publicDrive, /"includeItemsFromAllDrives", value: "true"/);
  assert.match(publicDrive, /"X-Goog-Drive-Resource-Keys"/);
  assert.match(publicDrive, /"X-Ios-Bundle-Identifier"/);
  assert.doesNotMatch(publicDrive, /Bearer |refreshToken|CloudOAuthGoogleClientID/);
  assert.doesNotMatch(publicDrive, /www\.dropbox\.com|https:\/\/drive\.google\.com\/uc/);
  assert.match(publicDrive, /throw NativeCinemaPublicDriveError\.denied/);
  assert.match(publicDrive, /return NativeCinemaPublicDrivePage/);
});

test('listing refreshes on demand and does not persist expired premieres', () => {
  assert.match(publisher, /\.task \{ if path\.isEmpty \{ await openRoot\(\) \} \}/);
  assert.match(publisher, /Button\("Actualizar esta carpeta"\)/);
  assert.match(publisher, /entries\.append\(contentsOf: page\.entries\.filter \{ known\.insert\(\$0\.id\)\.inserted \}\)/);
  assert.match(publisher, /cursor = page\.nextCursor/);
  assert.match(publisher, /\} while cursor != nil/);
  assert.match(publisher, /await loadPage\(reset: restartRequired\)/);
  assert.doesNotMatch(publisher, /Butto[n]\("Cargar más archivos de esta carpeta"\)/);
  assert.doesNotMatch(publisher, /FileManager\.default\.copyItem|catalogo\.json|JSONEncoder/);
});

test('AVFoundation progressive streaming uses documented byte ranges and a restricted iOS key', () => {
  assert.match(loader, /AVAssetResourceLoaderDelegate/);
  assert.match(loader, /asset\.resourceLoader\.setDelegate\(self, queue: loaderQueue\)/);
  assert.match(loader, /request\.setValue\("bytes=\\\(offset\)-\\\(offset \+ length - 1\)"/);
  assert.match(loader, /"X-Ios-Bundle-Identifier"/);
  assert.match(loader, /"X-Goog-Drive-Resource-Keys"/);
  assert.match(loader, /http\.statusCode == 206/);
  assert.match(loader, /information\.isByteRangeAccessSupported = true/);
  assert.match(loader, /dataRequest\?\.respond\(with: chunk\)/);
  assert.match(loader, /func resourceLoader\(_ resourceLoader: AVAssetResourceLoader,/);
  assert.doesNotMatch(loader, /AVURLAssetHTTPHeaderFieldsKey|Authorization", forHTTPHeaderField|drive\.readonly/);
  assert.match(player, /private var publicDriveLoader: NativeCinemaDriveResourceLoader\?/);
  assert.match(player, /publicDriveLoader\?\.cancel\(\)/);
  assert.match(publisher, /NativeCinemaDriveResourceLoader\(/);
});

test('fallback downloads are bounded, never imported to the personal library, with resume', () => {
  assert.match(publicDrive, /static let sizeLimit: Int64 = 2_000_000_000/);
  assert.match(publicDrive, /allowsCellularAccess = allowsCellular/);
  assert.match(publicDrive, /URLSessionConfiguration\.ephemeral/);
  assert.match(publicDrive, /func download\(/);
  assert.match(publisher, /func downloadAndPlay\(/);
  assert.match(publisher, /try player\.openTemporaryFile\(/);
  assert.match(player, /cinema\.cloud\.position\./);
  assert.doesNotMatch(publisher, /library\.importAudio|saveInPersonalLibrary/);
});

test('the new public directory text is translated into every supported language', () => {
  const required = [
    'Biblioteca de audiodescripción', 'Obras disponibles',
    'No hay obras compatibles en esta carpeta.',
    'El catálogo público de Google Drive necesita terminar su configuración.',
    'Reproducir: ',
    'Explorar catálogo audiodescrito',
    'Los catálogos públicos se actualizan desde Google Drive cuando la conexión pública está configurada. También puedes elegir carpetas autorizadas con tu propia cuenta.'
  ];
  for (const lang of ['en', 'pt', 'fr', 'it', 'de']) {
    const dictionary = read(lang + '.lproj/Localizable.strings');
    for (const key of required) {
      assert.ok(dictionary.includes('"' + key + '" = '), lang + ' missing ' + key);
    }
  }
});

test('only scoped Latino shortcut destinations are resolved, excluded aliases are not followed',()=>{
  assert.match(publicDrive,/Self\.digest\(policy\.alias \+ "\\n" \+ target\) == binding/);
  assert.match(publicDrive,/\$0\.parent == folder\.id && \$0\.alias == id/);
  assert.match(publicDrive,/if policy\.binding == nil \{ continue \}/);
  assert.match(publicDrive,/resolveApprovedShortcut\(value, policy: policy, ancestors: ancestors \+ \[folder\]\)/);
  assert.match(publicDrive,/current\["targetId"\] as\? String == target/);
  assert.match(publicDrive,/catch \{ incomplete = true \}/);
});
