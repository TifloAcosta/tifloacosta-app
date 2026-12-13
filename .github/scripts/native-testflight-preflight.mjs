// Read-only preflight for successive internal TestFlight builds.
const numeric = (value, label) => {
  if (typeof value !== 'string' || !/^[1-9][0-9]*$/.test(value) || !Number.isSafeInteger(Number(value)))
    throw Error('Número no verificable: ' + label);
  return Number(value);
};
export function plannedBuild(env) {
  // Retrying a workflow might duplicate an upload still invisible in Apple's API.
  if (env.GITHUB_RUN_ATTEMPT !== '1')
    throw Error('No repetir una ejecución de subida: verificar la compilación anterior y solicitar una nueva ejecución.');
  const run = numeric(env.GITHUB_RUN_NUMBER, 'ejecución GitHub');
  const candidate = Math.max(500003, 500000 + run);
  if (!Number.isSafeInteger(candidate)) throw Error('Número de compilación fuera de rango.');
  const value = String(candidate);
  for (const key of ['TIFLO_IOS_BUILD_NUMBER', 'IOS_BUILD_VERSION']) {
    if (env[key] !== undefined && env[key] !== value)
      throw Error('La compilación preparada no coincide con la comprobada: ' + key);
  }
  return value;
}
export async function collectApplePages(api, route) {
  const all = [], seen = new Set();
  const endpoint = new URL('https://api.appstoreconnect.apple.com/v1/' + route).pathname;
  while (route) {
    if (seen.has(route) || seen.size >= 1000) throw Error('Paginación Apple incompleta o repetida.');
    seen.add(route);
    const page = await api(route);
    if (!Array.isArray(page.data)) throw Error('Respuesta Apple sin lista verificable.');
    all.push(...page.data);
    const next = page.links?.next;
    if (!next) break;
    const url = new URL(next, 'https://api.appstoreconnect.apple.com/v1/' + route);
    if (url.origin !== 'https://api.appstoreconnect.apple.com' || url.pathname !== endpoint ||
        url.username || url.password || url.hash)
      throw Error('Enlace de paginación Apple no permitido.');
    route = url.pathname.slice('/v1/'.length) + url.search;
  }
  return all;
}
export function assertNewBuild(candidate, builds) {
  const target = numeric(candidate, 'candidato');
  let highest = 0;
  for (const build of builds) {
    const number = numeric(build.attributes?.version, 'compilación existente');
    highest = Math.max(highest, number);
    if (number >= target)
      throw Error('Compilación ' + candidate + ' duplicada o no superior a la existente ' + number + '. Verificar Apple antes de otra subida.');
    if (!['VALID', 'FAILED', 'INVALID'].includes(build.attributes?.processingState))
      throw Error('Hay una compilación anterior cuyo procesamiento no está resuelto: ' + number + '. Verificarla antes de otra subida.');
  }
  return highest;
}

// Check all iOS release trains, including the previous marketing version.
export async function collectIOSBuilds(api, appID) {
  if (typeof appID !== 'string' || !appID) throw Error('Aplicación Apple no verificable.');
  const trains = await collectApplePages(api, 'preReleaseVersions?filter%5Bapp%5D='+encodeURIComponent(appID)+'&filter%5Bplatform%5D=IOS&limit=200');
  const builds = [], seen = new Set();
  for (const train of trains) {
    if (typeof train.id !== 'string' || !train.id || seen.has(train.id) || train.attributes?.platform !== 'IOS')
      throw Error('Versión preliminar iOS no verificable.');
    seen.add(train.id);
    builds.push(...await collectApplePages(api, 'builds?filter%5BpreReleaseVersion%5D='+encodeURIComponent(train.id)+'&limit=200'));
  }
  return builds;
}
