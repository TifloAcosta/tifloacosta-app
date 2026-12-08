import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { canonicalLocale, filterVoices, deviceCompatibility, approvedPreview,
  voiceCatalogState, validateResearchCatalog } from "../shared/reader-neural-voice-catalog.mjs";
const catalog = JSON.parse(readFileSync(new URL("../shared/reader-neural-voice-catalog.json", import.meta.url), "utf8"));
test("inventory has six engines and 102 evidenced voice/locale combinations", () => {
  assert.deepEqual(validateResearchCatalog(catalog), { engines: 6, voices: 102 });
  assert.equal(catalog.voices.filter(v => v.engine === "kokoro").length, 54);
  assert.equal(catalog.voices.filter(v => v.engine === "phonon-en").length, 5);
  assert.ok(catalog.voices.filter(v => v.engine === "phonon-en").every(v => v.locale === "en-US"));
});
test("filter distinguishes regional variants and provider aliases", () => {
  assert.equal(canonicalLocale("ar-MSA"), null);
  const v = catalog.voices.find(v => v.providerLocale === "ar-MSA");
  assert.equal(v.locale, "ar");
  assert.ok(filterVoices(catalog, "ar").some(x => x.providerLocale === "ar-AE"));
  assert.ok(filterVoices(catalog, "en-GB").every(x => x.locale === "en-GB"));
  assert.ok(filterVoices(catalog, "en").some(x => x.locale === "en-US"));
  assert.equal(filterVoices(catalog, "es-ES").length, 0);
  assert.deepEqual(filterVoices(catalog, "invalid!"), []);
});
test("runtime minimum is not app minimum or actual device certification", () => {
  const e = catalog.engines.find(e => e.id === "kokoro");
  assert.equal(deviceCompatibility(e, {platform:"android",androidApi:26}).status, "incompatible-route");
  assert.equal(deviceCompatibility(e, {platform:"android",androidApi:35}).status, "evaluation");
  assert.equal(deviceCompatibility(e, {platform:"ios",iosMajor:17}).status, "evaluation");
  assert.equal(deviceCompatibility(e, {platform:"ios"}).status, "unknown");
  assert.equal(catalog.minimumApp.androidApi, 24);
  assert.equal(catalog.minimumApp.androidPrototypeApi, 26);
  assert.equal(deviceCompatibility(e, {platform:"android",androidApi:24}).status, "incompatible-route");
  assert.equal(catalog.minimumApp.ios, 17);
});
test("all research voices remain disabled for reading and installation", () => {
  for (const v of catalog.voices) {
    const s = voiceCatalogState(catalog, v.id, {platform:"ios",iosMajor:27});
    assert.equal(s.canDownload, false);
    assert.equal(s.canSelectForReading, false);
    assert.equal(!!s.preview, v.preview !== null);
  }
  assert.equal(catalog.voices.filter(v=>v.preview!==null).length,37);
  assert.equal(voiceCatalogState(catalog,"absent",{}),null);
});
test("preview requires individually approved rights, exact identity and trusted media", () => {
  const voice = structuredClone(catalog.voices[0]);
  const valid = {rightsApproved:true, voiceId:voice.id, locale:voice.locale,
    url:"https://tifloacosta.com/voices/example.wav", sha256:"a".repeat(64),
    bytes:48000, durationSeconds:1, mimeType:"audio/wav"};
  voice.preview = valid;
  assert.ok(approvedPreview(voice, catalog.previewPolicy));
  for (const patch of [{rightsApproved:false},{voiceId:"another"},{locale:"fr"},
    {url:"http://tifloacosta.com/a.wav"},{url:"https://tifloacosta.com.evil.example/a.wav"},
    {url:"https://evil.example@tifloacosta.com/a.wav"},{url:"https://tifloacosta.com/"},{url:"https://tifloacosta.com"},{url:"https://tifloacosta.com/a.wav?token=abc"},
    {sha256:"invalid"},{bytes:0},{bytes:4194305},{durationSeconds:31},{durationSeconds:Infinity},{mimeType:"application/octet-stream"}]) {
    voice.preview = {...valid,...patch};
    assert.equal(approvedPreview(voice,catalog.previewPolicy),null);
  }
});
test("reject duplicated identities, false approvals and untrusted preview metadata", () => {
  const c = structuredClone(catalog);
  c.voices.push(c.voices[0]);
  assert.throws(() => validateResearchCatalog(c));
  const d = structuredClone(catalog);
  d.engines[0].distributionApproved = true;
  assert.throws(() => validateResearchCatalog(d));
  const e = structuredClone(catalog);
  e.voices[0].preview = {url:"https://example.com/a.mp3"};
  assert.throws(() => validateResearchCatalog(e));
});

test("native packaged inventory is byte-for-byte identical to canonical research data", () => {
  const canonical = readFileSync(new URL("../shared/reader-neural-voice-catalog.json", import.meta.url));
  for (const path of ["android-native-prototype/app/src/main/assets/reader-neural-voice-catalog.json","android-native-prototype/app/src/test/resources/reader-neural-voice-catalog.json"]) {
    assert.deepEqual(readFileSync(new URL("../" + path, import.meta.url)), canonical);
  }
});
test("untrusted hosts cannot be introduced through catalog metadata", () => {
  const c = structuredClone(catalog);
  c.previewPolicy.trustedHosts.push("evil.example");
  assert.throws(() => validateResearchCatalog(c));
});

test("public evaluation assets are exact pinned identities, not arbitrary GitHub URLs",()=>{
const approved=catalog.voices.filter(v=>v.preview);assert.equal(approved.length,37);
assert.equal(approved.filter(v=>v.engine==="kokoro").length,32);assert.equal(approved.filter(v=>v.engine==="phonon-en").length,5);
for(const v of approved){assert.ok(approvedPreview(v,catalog.previewPolicy));assert.equal(v.preview.scope,"owner-authorized-evaluation-only");assert.equal(v.preview.listeningReviewPending,true);const p=v.preview;for(const patch of [{url:p.url.replace("6afaec89ed15fea317bc638e614f5042afca5bea","main")},{url:p.url.replace("TifloAcosta/tifloacosta-app","other/repo")},{url:p.url+"?x=1"},{url:p.url.replace(/[^/]+\.wav$/,"other.wav")},{sha256:"0".repeat(64)},{bytes:p.bytes+1},{durationSeconds:p.durationSeconds+1},{mimeType:"audio/mpeg"}])assert.equal(approvedPreview({...v,preview:{...p,...patch}},catalog.previewPolicy),null);}
});
