import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = readFileSync(new URL('../Sources/NativeReaderExternalVoiceCredentials.swift', import.meta.url), 'utf8');

test('La guía Gemini devuelve el foco al pegado al cerrar Google AI Studio', () => {
  assert.match(source, /\.sheet\(isPresented: \$showGoogle, onDismiss:/);
  assert.match(source, /focusPasteButton = true/);
  assert.match(source, /\.accessibilityFocused\(\$focusPasteButton\)/);
  assert.match(source, /NativeGeminiKeyBrowser\(isPresented: \$showGoogle\)/);
  assert.match(source, /func safariViewControllerDidFinish\(_ controller: SFSafariViewController\)/);
  assert.match(source, /parent\.isPresented = false/);
});

test('Después de copiar la clave, Guardar recibe el foco VoiceOver', () => {
  assert.match(source, /returnedFromGeminiGuide = true/);
  assert.match(source, /\.sheet\(isPresented: \$showGeminiGuide, onDismiss:/);
  assert.match(source, /focusGeminiSave = true/);
  assert.match(source, /focusGeminiPaste = true/);
  assert.match(source, /\.accessibilityFocused\(\$focusGeminiSave\)/);
});

test('Gemini solo lee portapapeles por iniciativa del usuario y guarda en Keychain', () => {
  assert.match(source, /Button\("Pegar la clave copiada"\)/);
  assert.match(source, /Button\("Pegar clave copiada"\)/);
  assert.match(source, /UIPasteboard\.general\.string/);
  assert.match(source, /NativeVoiceCredentialStore\.save\(keyInput, provider: "gemini"\)/);
  assert.match(source, /kSecAttrAccessibleWhenUnlockedThisDeviceOnly/);
  assert.doesNotMatch(source, /\.onAppear\s*\{[^}]*UIPasteboard/s);
});

test('La guía expone un único paso principal y evita controles innecesarios', () => {
  assert.match(source, /hasVisitedGoogle \? "Paso 2 de 2\. Pegar" : "Paso 1 de 2\. Crear y copiar"/);
  assert.match(source, /if !hasVisitedGoogle \{/);
  assert.match(source, /Button\("Abrir creación de clave en Google"\)/);
  assert.match(source, /Button\("Volver a Google AI Studio"\)/);
  assert.match(source, /hasVisitedGoogle = true/);
});

test('Después de Guardar, VoiceOver se dirige a Comprobar conexión', () => {
  assert.match(source, /@AccessibilityFocusState private var focusGeminiCheck: Bool/);
  assert.match(source, /focusGeminiCheck = true/);
  assert.match(source, /Button\("Comprobar conexión"\)/);
  assert.match(source, /\.accessibilityFocused\(\$focusGeminiCheck\)/);
});

test('Opciones avanzadas de Gemini se muestran solo con clave guardada', () => {
  assert.match(source, /if hasGeminiKey \{\s*Button\("Comprobar conexión"\)/);
  assert.match(source, /Button\("Escuchar muestra"\)/);
  assert.match(source, /Button\("Eliminar", role: \.destructive\)/);
});

const speech = readFileSync(new URL('../Sources/NativeGeminiSpeech.swift',import.meta.url),'utf8');
const settings = readFileSync(new URL('../Sources/NativeReaderSettings.swift',import.meta.url),'utf8');
test('una prueba de voz habilita el motor con la validación del modelo vigente',()=>{
 assert.match(source,/onValidated:\{\s*geminiValidated=true/);
 assert.match(source,/native-reader-gemini-validated-3\.8-flash-tts/);
 assert.match(settings,/native-reader-gemini-validated-3\.8-flash-tts/);
 assert.match(speech,/candidate\.play\(\)/);
 assert.match(speech,/task\?\.cancel\(\)/);
});

test('la prueba pendiente ofrece acceso directo a configuración desde el motor',()=>{
 assert.match(settings,/NativeReaderExternalVoiceDetailScreen\(provider:\.gemini\)/);
 assert.match(settings,/NativeGeminiStatusCopy.text\(0\)/);
 assert.match(speech,/NativeVoiceCredentialStore.get\("gemini"\)\)\s*==\s*credential/);
 assert.match(source,/if provider == "gemini" \{UserDefaults.standard.set\(false/);
});
