// Shared reference policy for native local-voice catalog adapters.
// This module performs no network, installation, synthesis or device profiling.
const sha256 = /^[a-f0-9]{64}$/;
const MAX_PREVIEW_BYTES = 4 * 1024 * 1024;
const MAX_PREVIEW_SECONDS = 30;
const TRUSTED_HOSTS = new Set(["tifloacosta.com", "www.tifloacosta.com"]);
export function canonicalLocale(value) {
  if (typeof value !== "string" || !value.trim()) return null;
  try { return Intl.getCanonicalLocales(value)[0] ?? null; } catch { return null; }
}
export function filterVoices(catalog, locale = null) {
  if (!locale) return catalog.voices.slice();
  const tag = canonicalLocale(locale);
  if (!tag) return [];
  const primary = new Intl.Locale(tag).language;
  // A generic language filter includes all known variants; a regional filter
  // is exact. A generic voice must not be relabelled as a regional voice.
  return catalog.voices.filter(voice => tag === primary
    ? new Intl.Locale(voice.locale).language === primary
    : voice.locale === tag);
}
export function deviceCompatibility(engine, device) {
  if (!device || !["ios", "android"].includes(device.platform))
    return { status: "unknown", reason: "unsupported-platform-or-unknown" };
  const minimum = device.platform === "ios" ? engine.route?.iosMin : engine.route?.androidMinApi;
  const version = device.platform === "ios" ? device.iosMajor : device.androidApi;
  if (!Number.isInteger(version) || version <= 0)
    return { status: "unknown", reason: "unknown-os-version" };
  if (Number.isInteger(minimum) && version < minimum)
    return { status: "incompatible-route", reason: "runtime-os-minimum", minimum };
  // Desktop inference and binary inspection cannot prove phone compatibility.
  if (!Number.isInteger(minimum) || engine.runtimeStatus !== "validated-on-device" ||
      engine.localRuntimeValidated !== true)
    return { status: "evaluation", reason: "native-validation-required" };
  return { status: "evaluation", reason: "per-device-validation-required" };
}
export function approvedPreview(voice, policy) {
  const p = voice?.preview;
  if (!p || p.rightsApproved !== true || p.voiceId !== voice.id ||
      p.locale !== voice.locale || !sha256.test(p.sha256 || "") ||
      !Number.isSafeInteger(p.bytes) || p.bytes <= 0 || p.bytes > MAX_PREVIEW_BYTES ||
      !Number.isFinite(p.durationSeconds) || p.durationSeconds <= 0 || p.durationSeconds > MAX_PREVIEW_SECONDS ||
      !["audio/wav", "audio/mpeg", "audio/mp4"].includes(p.mimeType)) return null;
  try {
    const u = new URL(p.url);
    if (u.protocol !== "https:" || u.username || u.password ||
        u.port || u.search || u.hash ||
        !Array.isArray(policy?.trustedHosts) ||
        !TRUSTED_HOSTS.has(u.hostname) || !policy.trustedHosts.includes(u.hostname) || !u.pathname || u.pathname === "/") return null;
    return { url: u.href, sha256: p.sha256, bytes: p.bytes,
      mimeType: p.mimeType, durationSeconds: p.durationSeconds };
  } catch { return null; }
}
export function voiceCatalogState(catalog, voiceId, device) {
  const voice = catalog.voices.find(v => v.id === voiceId);
  if (!voice) return null;
  const engine = catalog.engines.find(e => e.id === voice.engine);
  if (!engine) return null;
  return { voice, engine, compatibility: deviceCompatibility(engine, device),
    // Installation is deliberately disabled in Block 3. Rights for a sample
    // are separate from rights for the model. No implicit model download.
    canDownload: false, canSelectForReading: false,
    preview: approvedPreview(voice, catalog.previewPolicy) };
}
export function validateResearchCatalog(catalog) {
  if (catalog.schemaVersion !== 1 || catalog.purpose !== "research-inventory-not-download-catalog" ||
      catalog.minimumApp?.ios !== 17 || catalog.minimumApp?.androidApi !== 24 || catalog.minimumApp?.androidPrototypeApi !== 26)
    throw Error("Invalid schema or changed application minimum");
  const p = catalog.previewPolicy;
  if (!p?.allowOnlyApprovedSamples || p.allowUserText !== false || p.downloadModelForPreview !== false ||
      p.allowRemoteSynthesis !== false || p.allowPaidServices !== false || p.requireHashAndSize !== true ||
      p.requireHttps !== true || !Array.isArray(p.trustedHosts) || p.trustedHosts.some(host => !TRUSTED_HOSTS.has(host)))
    throw Error("Unsafe preview policy");
  const engines = new Map(), ids = new Set(), pairs = new Set();
  for (const e of catalog.engines) {
    if (!e.id || engines.has(e.id) || !e.name || e.availability !== "evaluation" ||
        e.distributionApproved !== false || e.localRuntimeValidated !== false ||
        !Array.isArray(e.notes) || !e.notes.length || !e.evidenceRuns?.length)
      throw Error("Unverified or duplicate engine: " + e.id);
    if (!Array.isArray(e.locales) || e.locales.some(x => canonicalLocale(x) !== x))
      throw Error("Invalid locale for " + e.id);
    if (e.model && (!Number.isSafeInteger(e.model.bytes) || e.model.bytes <= 0 ||
        !e.model.scope || (e.model.sha256 && !sha256.test(e.model.sha256))))
      throw Error("Invalid size/hash for " + e.id);
    engines.set(e.id, e);
  }
  for (const v of catalog.voices) {
    const e = engines.get(v.engine), pair = [v.engine, v.providerVoice, v.providerLocale].join("|");
    if (!v.id || ids.has(v.id) || pairs.has(pair) || !e || !v.providerVoice ||
        !v.providerLocale || canonicalLocale(v.locale) !== v.locale ||
        !e.locales.includes(v.locale) || !e.evidenceRuns.includes(v.evidenceRun))
      throw Error("Unverified or duplicate voice: " + v.id);
    if (v.preview !== null && !approvedPreview(v, catalog.previewPolicy))
      throw Error("Unapproved preview: " + v.id);
    ids.add(v.id); pairs.add(pair);
  }
  return { engines: engines.size, voices: ids.size };
}
