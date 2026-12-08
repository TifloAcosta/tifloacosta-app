// Block 3 research evidence only. No audio, URLs for playback, model download or product activation.
// Logs are prior CI results; 'prior-synthesis-only' never means a dedicated preview WAV exists.
import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
const catalog = JSON.parse(readFileSync(new URL("../shared/reader-neural-voice-catalog.json", import.meta.url), "utf8"));
const evidence = [
  {
    "id": "kokoro:af_alloy",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 331244,
    "sha256": "3da6995e5de941e6311a73a7198576cb81331a8390086f0c69644048c11a0ecc",
    "durationSeconds": 6.9,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:af_aoede",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 289244,
    "sha256": "0dbd1844351eb5b7343d359fb41dd8fb4483d3404ae890e07634a8da187cd982",
    "durationSeconds": 6.025,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:af_bella",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 310844,
    "sha256": "17520414019eb3d5026b41038035aaecd0ede2ca32b52a6d0188f1131d079b94",
    "durationSeconds": 6.475,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:af_heart",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 280844,
    "sha256": "7a70e197a916e188c41a66e54ccaf7a939d0f7171dff6d0f26f45f2b4a3674c8",
    "durationSeconds": 5.85,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:af_jessica",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 290444,
    "sha256": "9d194e920b9476148454193ab1874df14941f369534a6a392c8bc7a78d4468c4",
    "durationSeconds": 6.05,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:af_kore",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 286844,
    "sha256": "4d3fd3ac2f70cf44cb1a456f1be8153f5f650eb9f7c27fdc3ae58d9ae2b7b225",
    "durationSeconds": 5.975,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:af_nicole",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 400844,
    "sha256": "dfff65939ff97216f88e93467e27f257e4cb3af250d6cd827abab142fdfeabab",
    "durationSeconds": 8.35,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:af_nova",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 319244,
    "sha256": "9975fe4a4e939b83297ca7a7eba4b5b1bc68d0be0b138ef248736b5056c8febd",
    "durationSeconds": 6.65,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:af_river",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 283244,
    "sha256": "5149c2b4c56de5f181e0d142e6c7485f42b05e87e8bbec9324179d5dac2703a8",
    "durationSeconds": 5.9,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:af_sarah",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 327644,
    "sha256": "6279d3cbf233a4717967826a5a79c11c3374db36350b0e63de1007e6de6666f1",
    "durationSeconds": 6.825,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:af_sky",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 314444,
    "sha256": "a02d9d02d591cc1add77ffbf18774ee5ff3021c451aeb40ed287fa8351dfdcf0",
    "durationSeconds": 6.55,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:am_adam",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 297644,
    "sha256": "c4b39da12573e65b046f3f89c35c021a81bd98a1f0d1dfce429d30e3f3790c80",
    "durationSeconds": 6.2,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:am_echo",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 319244,
    "sha256": "e19bb1b52aa3f3f539cad35b65d7512ab3899adf7a136acd507b8fb400a3562d",
    "durationSeconds": 6.65,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:am_eric",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 286844,
    "sha256": "7756b121d0eed00faaab67d114104fb7e20b53c91815c42d2c5bacfc8ee57c94",
    "durationSeconds": 5.975,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:am_fenrir",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 273644,
    "sha256": "c98680173003ef4a0e227c6aeaf935576dfc6818673ed0b09da0ac0ff84c38e5",
    "durationSeconds": 5.7,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:am_liam",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 291644,
    "sha256": "8e57372a8d667a5aa70656e986589233aa748256fd56d32883d9d87ca7750e0f",
    "durationSeconds": 6.075,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:am_michael",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 333644,
    "sha256": "d7ef5932998ca27c6b92c8867464aadf52c011c0987de3f2532080c60ed1203e",
    "durationSeconds": 6.95,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:am_onyx",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 318044,
    "sha256": "c3b3b162e7515e57480b357fcbeefa7e1655247632a0ac73c4004cd81a74316a",
    "durationSeconds": 6.625,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:am_puck",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 277244,
    "sha256": "32c0dd2b03f3d9b26f91279ff83c39150183959deee528bff330ee7bc08a3d48",
    "durationSeconds": 5.775,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:am_santa",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 296444,
    "sha256": "d84c585ef35a9987c4b429cb345faeff44065427a1457612380bbd366640f049",
    "durationSeconds": 6.175,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:bf_alice",
    "locale": "en-GB",
    "providerLocale": "en-GB",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 308444,
    "sha256": "326f2349a725cbb52e711a8364c79e30f358bc7084263e924cb5c0b8e35d2c00",
    "durationSeconds": 6.425,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:bf_emma",
    "locale": "en-GB",
    "providerLocale": "en-GB",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 302444,
    "sha256": "87139ed2b228a456a7f17f2f10508093d73b4d34c2fdcd7a1fe197094847b8f4",
    "durationSeconds": 6.3,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:bf_isabella",
    "locale": "en-GB",
    "providerLocale": "en-GB",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 309644,
    "sha256": "59ce5ce75f4d21eabd385dcbccdec6bb0628cb8bbe190a366db760066054c03c",
    "durationSeconds": 6.45,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:bf_lily",
    "locale": "en-GB",
    "providerLocale": "en-GB",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 314444,
    "sha256": "4e5f01e42dd606ae7200552c4f4756dc11db3dfa6873bb09098f64896b2d6f12",
    "durationSeconds": 6.55,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:bm_daniel",
    "locale": "en-GB",
    "providerLocale": "en-GB",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 300044,
    "sha256": "2e9fe4848065b7ab9d5cbe77d79b8ffa0c7ead3a7ef3b3d4d1998b93351665cf",
    "durationSeconds": 6.25,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:bm_fable",
    "locale": "en-GB",
    "providerLocale": "en-GB",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 322844,
    "sha256": "e1f66d6ca64b4823bc7568fcbaae477e8014f10a2a0718454cac24ac0b4d6f75",
    "durationSeconds": 6.725,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:bm_george",
    "locale": "en-GB",
    "providerLocale": "en-GB",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 337244,
    "sha256": "bd336f33e67b829cb8c997a4fe991410ee711786e6e37148129f32e64de4dfc9",
    "durationSeconds": 7.025,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:bm_lewis",
    "locale": "en-GB",
    "providerLocale": "en-GB",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 330044,
    "sha256": "284df96974957c24611c52e44aa9c5005b30e82d2ab0d600b3a5499ce82afb42",
    "durationSeconds": 6.875,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:ef_dora",
    "locale": "es",
    "providerLocale": "es",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 286844,
    "sha256": "b642b4a22638051d176152afc1d9fcb4634ac749697fba31ef7e38f615407042",
    "durationSeconds": 5.975,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:em_alex",
    "locale": "es",
    "providerLocale": "es",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 296444,
    "sha256": "9c43d0483622ab7bf9077aa6ccaa6aa770d9bef6c0b24c57e7aa081733af476e",
    "durationSeconds": 6.175,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:em_santa",
    "locale": "es",
    "providerLocale": "es",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 291644,
    "sha256": "f5c0fa7d30a52647bacd8ff8827aaa0c7b5be6205d8f380af0c593db4aeffc0a",
    "durationSeconds": 6.075,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:ff_siwis",
    "locale": "fr",
    "providerLocale": "fr",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 302444,
    "sha256": "899c4b6f53f6c7c96cf974cbd28dfcc1434dee515f45a0aec019df6f510e09ae",
    "durationSeconds": 6.3,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:hf_alpha",
    "locale": "hi",
    "providerLocale": "hi",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 470444,
    "sha256": "a749e00e73364b4df03f8c3bc18fb1a4b1d34f960f7ee7e22924147ab38c7f17",
    "durationSeconds": 9.8,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:hf_beta",
    "locale": "hi",
    "providerLocale": "hi",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 442844,
    "sha256": "b9b48b88de0bc6f86f0f042182df4dee13149fbbe4286f7f492519acdff04c41",
    "durationSeconds": 9.225,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:hm_omega",
    "locale": "hi",
    "providerLocale": "hi",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 470444,
    "sha256": "c8ee8e8989a20de0b4f6d35fd338849226c2fc25717a0195a52cdc5ca13e5f52",
    "durationSeconds": 9.8,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:hm_psi",
    "locale": "hi",
    "providerLocale": "hi",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 466844,
    "sha256": "10f4024d1274e53aa0314e945ffc5894694345ebb90833755a961221f18d550d",
    "durationSeconds": 9.725,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:if_sara",
    "locale": "it",
    "providerLocale": "it",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 308444,
    "sha256": "565d65873dbe1b644099c55a1187d44b7cf591b9daedb71d7b4371f34fc66c3f",
    "durationSeconds": 6.425,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:im_nicola",
    "locale": "it",
    "providerLocale": "it",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 322844,
    "sha256": "118c6a505e4faa5dac7bd6d3c802db032692c0fd75790fbe4263d0debe2c7317",
    "durationSeconds": 6.725,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:jf_alpha",
    "locale": "ja",
    "providerLocale": "ja",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 249982,
    "sha256": "e7020538432bf6d107bb31bcb4f7996a1026a2d7a836d5b073b2442150e46e75",
    "durationSeconds": 5.207041666666667,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:jf_gongitsune",
    "locale": "ja",
    "providerLocale": "ja",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 310438,
    "sha256": "d0ee01fe5d52a4b917033854e85baddbf8b39566c53c99795b074f19ddf592d5",
    "durationSeconds": 6.466541666666667,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:jf_nezumi",
    "locale": "ja",
    "providerLocale": "ja",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 266782,
    "sha256": "c03fcfcd083488cd054b0d18a97b98cc213a39171b98f36719392b7155dd6ae0",
    "durationSeconds": 5.557041666666667,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:jf_tebukuro",
    "locale": "ja",
    "providerLocale": "ja",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 290766,
    "sha256": "c538b7c7b69430083cda0d425d393259f9a67a4893117e6f4b9dc7d1b4df609e",
    "durationSeconds": 6.056708333333333,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:jm_kumo",
    "locale": "ja",
    "providerLocale": "ja",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 281912,
    "sha256": "fd3161fbe9719d54cc3bb7f4d8ef4f4d9741e7fa6d3df0b4b7b048a634c78c14",
    "durationSeconds": 5.87225,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:pf_dora",
    "locale": "pt-BR",
    "providerLocale": "pt-BR",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 254444,
    "sha256": "6158afa35cecd9e4fbfb10b15bdfd9368bbf10f0124c7faba77988388f4fc899",
    "durationSeconds": 5.3,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:pm_alex",
    "locale": "pt-BR",
    "providerLocale": "pt-BR",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 258044,
    "sha256": "fb0133428c6eb5321ec494ee55e8f9325bed9f8c6cb1198adc4fe2cfb6693e73",
    "durationSeconds": 5.375,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:pm_santa",
    "locale": "pt-BR",
    "providerLocale": "pt-BR",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 260444,
    "sha256": "70a95e63468ab769af70637ce0a288c2db9f3e425bb6ba4ccd492882d55fca24",
    "durationSeconds": 5.425,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "kokoro:zf_xiaobei",
    "locale": "zh-CN",
    "providerLocale": "zh-CN",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 282362,
    "sha256": "e0f0395416baeaa9bcec94ef1971cfe7c6465fcb54060871acbf9d9f5791d567",
    "durationSeconds": 5.881625,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained",
      "phoneme-dropped"
    ]
  },
  {
    "id": "kokoro:zf_xiaoni",
    "locale": "zh-CN",
    "providerLocale": "zh-CN",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 251720,
    "sha256": "fa3d3f8db02d918014ffe79ade0bd8dff76871efb43193ad15baae394a48ce7d",
    "durationSeconds": 5.24325,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained",
      "phoneme-dropped"
    ]
  },
  {
    "id": "kokoro:zf_xiaoxiao",
    "locale": "zh-CN",
    "providerLocale": "zh-CN",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 252724,
    "sha256": "31bb11d32ffcea88be0a6054ef8146879411572ec8056e0f616d17ff83a1b538",
    "durationSeconds": 5.264166666666667,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained",
      "phoneme-dropped"
    ]
  },
  {
    "id": "kokoro:zf_xiaoyi",
    "locale": "zh-CN",
    "providerLocale": "zh-CN",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 242394,
    "sha256": "ccf640fa662e73db2b29b5ffdaee9f46dd79f815be7d657283603086e0d3c425",
    "durationSeconds": 5.048958333333333,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained",
      "phoneme-dropped"
    ]
  },
  {
    "id": "kokoro:zm_yunjian",
    "locale": "zh-CN",
    "providerLocale": "zh-CN",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 248842,
    "sha256": "655820b15327a5e7efa795105edbe828b916ea36a45ad2e4c00a62521f1ee272",
    "durationSeconds": 5.183291666666666,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained",
      "phoneme-dropped"
    ]
  },
  {
    "id": "kokoro:zm_yunxi",
    "locale": "zh-CN",
    "providerLocale": "zh-CN",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 229676,
    "sha256": "3528d316a7f811caa266466a15a736d0c961077078040e9a9c0efd9a0f93546c",
    "durationSeconds": 4.784,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained",
      "phoneme-dropped"
    ]
  },
  {
    "id": "kokoro:zm_yunxia",
    "locale": "zh-CN",
    "providerLocale": "zh-CN",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 248814,
    "sha256": "d8cea7b5aa5e75ed0712590c61622ed55a8320753deeecc4623e06d713732095",
    "durationSeconds": 5.182708333333333,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained",
      "phoneme-dropped"
    ]
  },
  {
    "id": "kokoro:zm_yunyang",
    "locale": "zh-CN",
    "providerLocale": "zh-CN",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306360,
    "bytes": 230898,
    "sha256": "9604e912aaa1c6e3dc288229ec9087fb56aea326ccd3554639a5daef6e0cf98f",
    "durationSeconds": 4.809458333333334,
    "modelRevision": "bdb0c6b9f81ad6622711236de0d1f1188b296fca",
    "modelSha256": "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained",
      "phoneme-dropped"
    ]
  },
  {
    "id": "phonon-en:freya",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306877,
    "bytes": 276524,
    "sha256": "457bd99cc82a8a2058c2419a9515920f8db79eb8e04d545f7de6e62c51fccee0",
    "durationSeconds": 5.76,
    "modelRevision": "e01ceb6",
    "modelSha256": "b33a9a0d65acec36762db38a2bff6d899f4aab34b196bb56d89fab5665eabebe",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "phonon-en:claire",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306877,
    "bytes": 272684,
    "sha256": "fcd25797c821003e249e5dc8a1fac159498319183746f6b823929ee4c90c8c61",
    "durationSeconds": 5.68,
    "modelRevision": "e01ceb6",
    "modelSha256": "b33a9a0d65acec36762db38a2bff6d899f4aab34b196bb56d89fab5665eabebe",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "phonon-en:lukas",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306877,
    "bytes": 280364,
    "sha256": "3021b2d54f439fc4d03223d5a5e6f81ae9101a16e4535de610527fd740d367b8",
    "durationSeconds": 5.84,
    "modelRevision": "e01ceb6",
    "modelSha256": "b33a9a0d65acec36762db38a2bff6d899f4aab34b196bb56d89fab5665eabebe",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "phonon-en:sofia",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306877,
    "bytes": 276524,
    "sha256": "ee7b9e8a91ea38ad56f025e32d743c6a0f5e7f9b3cc6eca76083ea2975cff0e2",
    "durationSeconds": 5.76,
    "modelRevision": "e01ceb6",
    "modelSha256": "b33a9a0d65acec36762db38a2bff6d899f4aab34b196bb56d89fab5665eabebe",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "phonon-en:lucas",
    "locale": "en-US",
    "providerLocale": "en-US",
    "stage": "verified-diagnostic-wav",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48157652959,
    "job": 147801306877,
    "bytes": 276524,
    "sha256": "691938c9a648b48cb11c797afda7111d79d2b13ad94bc8ccbbf16bcfa865948e",
    "durationSeconds": 5.76,
    "modelRevision": "e01ceb6",
    "modelSha256": "b33a9a0d65acec36762db38a2bff6d899f4aab34b196bb56d89fab5665eabebe",
    "reviewFlags": [
      "rights-not-cleared",
      "audio-not-retained"
    ]
  },
  {
    "id": "supertonic3:F1:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "numbers_dates_dialogue",
    "durationSeconds": 6.548027210884354,
    "observations": 4,
    "peakMax": 0.3976346254348755,
    "nearFullScaleRatioMax": 0,
    "asrCases": 4,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "asr-discrepancy"
    ]
  },
  {
    "id": "supertonic3:F2:en",
    "locale": "en",
    "providerLocale": "en",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "numbers_dates_dialogue",
    "durationSeconds": 5.50312925170068,
    "observations": 1,
    "peakMax": 0.3287884593009949,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "supertonic3:F3:de",
    "locale": "de",
    "providerLocale": "de",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "numbers_dates_dialogue",
    "durationSeconds": 7.383945578231293,
    "observations": 1,
    "peakMax": 0.4580037593841553,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "asr-discrepancy"
    ]
  },
  {
    "id": "supertonic3:F4:fr",
    "locale": "fr",
    "providerLocale": "fr",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "numbers_dates_dialogue",
    "durationSeconds": 5.50312925170068,
    "observations": 1,
    "peakMax": 0.36407041549682617,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "supertonic3:F5:it",
    "locale": "it",
    "providerLocale": "it",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "numbers_dates_dialogue",
    "durationSeconds": 7.592925170068027,
    "observations": 1,
    "peakMax": 0.2660502791404724,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "asr-discrepancy"
    ]
  },
  {
    "id": "supertonic3:M1:pt",
    "locale": "pt",
    "providerLocale": "pt",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "numbers_dates_dialogue",
    "durationSeconds": 6.408707482993197,
    "observations": 1,
    "peakMax": 0.3661791980266571,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "supertonic3:M2:ko",
    "locale": "ko",
    "providerLocale": "ko",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "numbers_dates_dialogue",
    "durationSeconds": 6.617687074829932,
    "observations": 1,
    "peakMax": 0.5054274797439575,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "asr-discrepancy"
    ]
  },
  {
    "id": "supertonic3:M3:ja",
    "locale": "ja",
    "providerLocale": "ja",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "numbers_dates_dialogue",
    "durationSeconds": 6.130068027210885,
    "observations": 1,
    "peakMax": 0.36398977041244507,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "supertonic3:M4:hi",
    "locale": "hi",
    "providerLocale": "hi",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "numbers_dates_dialogue",
    "durationSeconds": 5.433469387755102,
    "observations": 1,
    "peakMax": 0.354315847158432,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "asr-discrepancy"
    ]
  },
  {
    "id": "supertonic3:M5:ar",
    "locale": "ar",
    "providerLocale": "ar",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "numbers_dates_dialogue",
    "durationSeconds": 7.732244897959184,
    "observations": 1,
    "peakMax": 0.29856619238853455,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "asr-discrepancy"
    ]
  },
  {
    "id": "supertonic3:F2:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "voice_smoke",
    "durationSeconds": 2.647074829931973,
    "observations": 1,
    "peakMax": 0.3989633023738861,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "supertonic3:F3:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "voice_smoke",
    "durationSeconds": 2.8560544217687074,
    "observations": 1,
    "peakMax": 0.2640343904495239,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "supertonic3:F4:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "voice_smoke",
    "durationSeconds": 2.507755102040816,
    "observations": 1,
    "peakMax": 0.29677680134773254,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "asr-discrepancy"
    ]
  },
  {
    "id": "supertonic3:F5:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "voice_smoke",
    "durationSeconds": 2.647074829931973,
    "observations": 1,
    "peakMax": 0.2517719864845276,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "supertonic3:M1:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "voice_smoke",
    "durationSeconds": 2.786394557823129,
    "observations": 1,
    "peakMax": 0.44501519203186035,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "supertonic3:M2:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "voice_smoke",
    "durationSeconds": 2.716734693877551,
    "observations": 1,
    "peakMax": 0.5781501531600952,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "supertonic3:M3:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "voice_smoke",
    "durationSeconds": 2.4380952380952383,
    "observations": 1,
    "peakMax": 0.4379628300666809,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "supertonic3:M4:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "voice_smoke",
    "durationSeconds": 2.647074829931973,
    "observations": 1,
    "peakMax": 0.2974661886692047,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "supertonic3:M5:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48134124459,
    "job": 147717882072,
    "case": "voice_smoke",
    "durationSeconds": 2.786394557823129,
    "observations": 1,
    "peakMax": 0.5685379505157471,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "kitten-pico-es:elena:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133604866,
    "job": 147716052248,
    "case": "basic",
    "durationSeconds": 2.375,
    "observations": 9,
    "peakMax": 0.5566470623016357,
    "nearFullScaleRatioMax": 0,
    "asrCases": 9,
    "asrFlags": 7,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "asr-discrepancy",
      "experimental-frontend"
    ]
  },
  {
    "id": "kitten-pico-es:mateo:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133604866,
    "job": 147716052248,
    "case": "basic",
    "durationSeconds": 2.375,
    "observations": 9,
    "peakMax": 1.5190224647521973,
    "nearFullScaleRatioMax": 0.0010451977401129944,
    "asrCases": 9,
    "asrFlags": 7,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "amplitude-review",
      "asr-discrepancy",
      "experimental-frontend"
    ]
  },
  {
    "id": "kitten-pico-es:pablo:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133604866,
    "job": 147716052248,
    "case": "basic",
    "durationSeconds": 2.325,
    "observations": 9,
    "peakMax": 1.4000965356826782,
    "nearFullScaleRatioMax": 0.0009433962264150943,
    "asrCases": 9,
    "asrFlags": 9,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "amplitude-review",
      "asr-discrepancy",
      "experimental-frontend"
    ]
  },
  {
    "id": "kitten-pico-es:sofia:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133604866,
    "job": 147716052248,
    "case": "basic",
    "durationSeconds": 2.425,
    "observations": 9,
    "peakMax": 0.9036481976509094,
    "nearFullScaleRatioMax": 0,
    "asrCases": 9,
    "asrFlags": 6,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "asr-discrepancy",
      "experimental-frontend"
    ]
  },
  {
    "id": "moss-nano:Junhao:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133619263,
    "job": 147716099921,
    "case": "plain_sentences",
    "durationSeconds": 6.16,
    "observations": 2,
    "peakMax": 0.999969482421875,
    "nearFullScaleRatioMax": 0.000037202380952380956,
    "asrCases": 2,
    "asrFlags": 2,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "amplitude-review",
      "asr-discrepancy"
    ]
  },
  {
    "id": "moss-nano:Junhao:en",
    "locale": "en",
    "providerLocale": "en",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133619263,
    "job": 147716099921,
    "case": "plain_sentences",
    "durationSeconds": 6,
    "observations": 1,
    "peakMax": 0.944091796875,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "moss-nano:Junhao:de",
    "locale": "de",
    "providerLocale": "de",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133619263,
    "job": 147716099921,
    "case": "plain_sentences",
    "durationSeconds": 7.28,
    "observations": 1,
    "peakMax": 0.999969482421875,
    "nearFullScaleRatioMax": 0.0001230540293040293,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "amplitude-review",
      "asr-discrepancy"
    ]
  },
  {
    "id": "moss-nano:Junhao:fr",
    "locale": "fr",
    "providerLocale": "fr",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133619263,
    "job": 147716099921,
    "case": "plain_sentences",
    "durationSeconds": 7.2,
    "observations": 1,
    "peakMax": 0.999969482421875,
    "nearFullScaleRatioMax": 0.00005497685185185185,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "amplitude-review",
      "asr-discrepancy"
    ]
  },
  {
    "id": "moss-nano:Junhao:it",
    "locale": "it",
    "providerLocale": "it",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133619263,
    "job": 147716099921,
    "case": "plain_sentences",
    "durationSeconds": 8.08,
    "observations": 1,
    "peakMax": 0.846527099609375,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "asr-discrepancy"
    ]
  },
  {
    "id": "moss-nano:Junhao:pt",
    "locale": "pt",
    "providerLocale": "pt",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133619263,
    "job": 147716099921,
    "case": "plain_sentences",
    "durationSeconds": 9.28,
    "observations": 1,
    "peakMax": 0.999969482421875,
    "nearFullScaleRatioMax": 0.00021776221264367817,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "amplitude-review",
      "asr-discrepancy"
    ]
  },
  {
    "id": "moss-nano:Junhao:zh",
    "locale": "zh",
    "providerLocale": "zh",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133619263,
    "job": 147716099921,
    "case": "plain_sentences",
    "durationSeconds": 5.12,
    "observations": 1,
    "peakMax": 0.999969482421875,
    "nearFullScaleRatioMax": 0.00003255208333333333,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "amplitude-review",
      "asr-discrepancy"
    ]
  },
  {
    "id": "magpie:0:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133629322,
    "job": 147716134338,
    "case": "plain_sentences",
    "durationSeconds": 6.03718820861678,
    "observations": 2,
    "peakMax": 0.58233642578125,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "magpie:1:en",
    "locale": "en",
    "providerLocale": "en",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133629322,
    "job": 147716134338,
    "case": "plain_sentences",
    "durationSeconds": 5.108390022675737,
    "observations": 2,
    "peakMax": 0.47222900390625,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "magpie:2:de",
    "locale": "de",
    "providerLocale": "de",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133629322,
    "job": 147716134338,
    "case": "plain_sentences",
    "durationSeconds": 7.987664399092971,
    "observations": 2,
    "peakMax": 0.471221923828125,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "asr-discrepancy"
    ]
  },
  {
    "id": "magpie:3:fr",
    "locale": "fr",
    "providerLocale": "fr",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133629322,
    "job": 147716134338,
    "case": "plain_sentences",
    "durationSeconds": 6.6873469387755105,
    "observations": 2,
    "peakMax": 0.50433349609375,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "asr-discrepancy"
    ]
  },
  {
    "id": "magpie:4:it",
    "locale": "it",
    "providerLocale": "it",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133629322,
    "job": 147716134338,
    "case": "plain_sentences",
    "durationSeconds": 7.801904761904762,
    "observations": 2,
    "peakMax": 0.546875,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 1,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "asr-discrepancy"
    ]
  },
  {
    "id": "magpie:3:ko",
    "locale": "ko",
    "providerLocale": "ko",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48126746280,
    "job": 147691693707,
    "case": "numbers_dates_dialogue",
    "durationSeconds": 6.501587301587302,
    "observations": 1,
    "peakMax": 0.509246826171875,
    "nearFullScaleRatioMax": 0,
    "asrCases": 0,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "exact-voice-locale-asr-pending"
    ]
  },
  {
    "id": "magpie:4:hi",
    "locale": "hi",
    "providerLocale": "hi",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48126746280,
    "job": 147691693707,
    "case": "numbers_dates_dialogue",
    "durationSeconds": 5.6656689342403626,
    "observations": 1,
    "peakMax": 0.538055419921875,
    "nearFullScaleRatioMax": 0,
    "asrCases": 0,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "exact-voice-locale-asr-pending"
    ]
  },
  {
    "id": "magpie:1:vi",
    "locale": "vi",
    "providerLocale": "vi",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48126746280,
    "job": 147691693707,
    "case": "numbers_dates_dialogue",
    "durationSeconds": 4.179591836734694,
    "observations": 1,
    "peakMax": 0.690185546875,
    "nearFullScaleRatioMax": 0,
    "asrCases": 0,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "exact-voice-locale-asr-pending"
    ]
  },
  {
    "id": "magpie:4:es",
    "locale": "es",
    "providerLocale": "es",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48133629322,
    "job": 147716134338,
    "case": "repeated_1",
    "durationSeconds": 11.42421768707483,
    "observations": 4,
    "peakMax": 0.548980712890625,
    "nearFullScaleRatioMax": 0,
    "asrCases": 1,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated"
    ]
  },
  {
    "id": "magpie:0:pt-BR",
    "locale": "pt-BR",
    "providerLocale": "pt-BR",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48127750393,
    "job": 147695290580,
    "case": "locale-probe",
    "durationSeconds": 7.058866213151927,
    "observations": 1,
    "peakMax": null,
    "nearFullScaleRatioMax": null,
    "asrCases": 0,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "no-peak-or-exact-voice-locale-asr",
      "exact-voice-locale-asr-pending"
    ]
  },
  {
    "id": "magpie:0:ar-MSA",
    "locale": "ar",
    "providerLocale": "ar-MSA",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48127750393,
    "job": 147695290580,
    "case": "locale-probe",
    "durationSeconds": 2.693514739229025,
    "observations": 1,
    "peakMax": null,
    "nearFullScaleRatioMax": null,
    "asrCases": 0,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "no-peak-or-exact-voice-locale-asr",
      "exact-voice-locale-asr-pending"
    ]
  },
  {
    "id": "magpie:0:ar-AE",
    "locale": "ar-AE",
    "providerLocale": "ar-AE",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48127750393,
    "job": 147695290580,
    "case": "locale-probe",
    "durationSeconds": 2.136235827664399,
    "observations": 1,
    "peakMax": null,
    "nearFullScaleRatioMax": null,
    "asrCases": 0,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "no-peak-or-exact-voice-locale-asr",
      "exact-voice-locale-asr-pending"
    ]
  },
  {
    "id": "magpie:0:ar-SA",
    "locale": "ar-SA",
    "providerLocale": "ar-SA",
    "stage": "prior-synthesis-only",
    "rightsApproved": false,
    "publicPreview": false,
    "run": 48127750393,
    "job": 147695290580,
    "case": "locale-probe",
    "durationSeconds": 1.5789569160997732,
    "observations": 1,
    "peakMax": null,
    "nearFullScaleRatioMax": null,
    "asrCases": 0,
    "asrFlags": 0,
    "reviewFlags": [
      "rights-not-cleared",
      "dedicated-preview-not-generated",
      "no-peak-or-exact-voice-locale-asr",
      "exact-voice-locale-asr-pending"
    ]
  }
];
test("block 3 evidence covers each exact catalog identity without approving any sample", () => {
  assert.equal(evidence.length, catalog.voices.length);
  assert.equal(new Set(evidence.map(x=>x.id)).size, evidence.length);
  for(const entry of evidence){
    const v=catalog.voices.find(x=>x.id===entry.id);
    assert.ok(v, entry.id);
    assert.equal(entry.locale,v.locale);
    assert.equal(entry.providerLocale,v.providerLocale);
    assert.equal(entry.rightsApproved,false);
    assert.equal(entry.publicPreview,false);
    // Historical diagnostics never approved the separately regenerated public evaluation assets.
    if(v.preview)assert.equal(v.preview.scope,"owner-authorized-evaluation-only");
    assert.ok(Number.isSafeInteger(entry.run)&&Number.isSafeInteger(entry.job));
    assert.ok(Number.isFinite(entry.durationSeconds)&&entry.durationSeconds>0);
  }
});
test("59 dedicated candidate WAV diagnostics are distinct and never presented as approved assets", () => {
  const rows=evidence.filter(x=>x.stage==="verified-diagnostic-wav");
  assert.equal(rows.length,59);
  assert.equal(new Set(rows.map(x=>x.sha256)).size,59);
  for(const r of rows){
    const v=catalog.voices.find(x=>x.id===r.id);
    const e=catalog.engines.find(x=>x.id===v.engine);
    assert.match(r.sha256,/^[a-f0-9]{64}$/);
    assert.equal(r.modelSha256,e.model.sha256);
    assert.equal(r.modelRevision,e.model.revision);
    assert.ok(r.bytes>44&&r.bytes<=4*1024*1024&&r.durationSeconds<=30);
    assert.ok(r.reviewFlags.includes("audio-not-retained"));
    if(r.locale==="zh-CN")assert.ok(r.reviewFlags.includes("phoneme-dropped"));
  }
});
test("43 remaining combinations have prior synthesis evidence but no dedicated preview hash or authorization", () => {
  const rows=evidence.filter(x=>x.stage==="prior-synthesis-only");
  assert.equal(rows.length,43);
  for(const r of rows){
    assert.ok(!("sha256" in r));
    assert.ok(r.reviewFlags.includes("dedicated-preview-not-generated"));
    if(r.peakMax>=.999)assert.ok(r.reviewFlags.includes("amplitude-review"));
    if(r.asrFlags>0)assert.ok(r.reviewFlags.includes("asr-discrepancy"));
    if(r.asrCases===0)assert.ok(r.reviewFlags.includes("exact-voice-locale-asr-pending"));
  }
});
