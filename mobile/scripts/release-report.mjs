import { toPlayReleaseNotes } from './release-request.mjs';

function status(value) {
  return value ? 'CORRECTO' : 'FALLO';
}

export function buildReleaseInfo(data = {}) {
  const checks = data.checks || {};
  return [
    'COMPILACIÓN ANDROID',
    `Versión: ${data.versionName || ''}`,
    `Código: ${data.versionCode ?? ''}`,
    `Pista: ${data.track || ''}`,
    `Estado: ${data.status || ''}`,
    `Commit: ${data.commit || ''}`,
    `Pruebas: ${status(checks.tests)}`,
    `Firma: ${checks.signing ? 'CORRECTA' : 'FALLO'}`,
    `AAB: ${status(checks.aab)}`,
    `APK: ${checks.apk === null ? 'NO GENERADA (publicación AAB)' : status(checks.apk)}`,
    ...(checks.neural18 === true ? ['Voces neuronales: CORRECTO'] : []),
    `OneSignal: ${status(checks.oneSignal)}`,
    ''
  ].join('\n');
}

export function buildGithubSummary(data = {}) {
  const checks = data.checks || {};
  return [
    '## Compilación Android',
    '',
    `- Versión: ${data.versionName || ''}`,
    `- Código: ${data.versionCode ?? ''}`,
    `- Pista: ${data.track || ''}`,
    `- Estado: ${data.status || ''}`,
    `- Pruebas: ${status(checks.tests)}`,
    `- Firma: ${checks.signing ? 'CORRECTA' : 'FALLO'}`,
    `- AAB: ${status(checks.aab)}`,
    `- APK: ${checks.apk === null ? 'NO GENERADA (publicación AAB)' : status(checks.apk)}`,
    ...(checks.neural18 === true ? ['- Voces neuronales: CORRECTO'] : []),
    `- OneSignal: ${status(checks.oneSignal)}`,
    data.artifact ? `- Paquete: ${data.artifact}` : '',
    ''
  ].filter(Boolean).join('\n');
}

export function buildPlayNotes(request = {}) {
  return toPlayReleaseNotes(request.notes)
    .map(({ language, text }) => `<${language}>\n${text}\n</${language}>\n`)
    .join('\n');
}
