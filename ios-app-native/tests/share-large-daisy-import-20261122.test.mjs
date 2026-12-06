import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const load = file => readFileSync(new URL('../' + file, import.meta.url), 'utf8');
const ext = load('ShareExtension/ShareViewController.swift');
const formats = load('Sources/NativeReaderFormats.swift');
const inbox = load('Sources/NativeShareInbox.swift');

test('files shared into the inbox use available storage', () => {
  assert.match(ext, /provider\.loadFileRepresentation\(forTypeIdentifier: identifier\)/);
  assert.match(ext, /free\.int64Value - fileSize\.int64Value < 16_000_000/);
  assert.match(ext, /try manager\.copyItem\(at: file, to: destination\)/);
  assert.doesNotMatch(ext, /fileTransferLimit|maxArchiveBytes/);
});

test('data-only providers remain bounded to 100 MiB to avoid allocating huge buffers', () => {
  assert.match(ext, /private let maxInMemoryBytes: Int64 = 100 \* 1024 \* 1024/);
  assert.match(ext, /Int64\(data\.count\) <= self\.maxInMemoryBytes/);
  assert.doesNotMatch(ext, /Int64\(data\.count\) <= self\.maxArchiveBytes/);
});

test('reader checks available space for both ZIP and DAISY', () => {
  assert.match(formats, /let isAudioArchive = ext == "zip" \|\| ext == "daisy"/);
  assert.match(formats, /try requireStorage\(needed, at: directory\)/);
  assert.ok(formats.includes('total.addingReportingOverflow(entry.uncompressedSize)'));
  assert.match(formats, /guard isDaisy \|\| \(ext == "zip" && !audioFiles\.isEmpty\)/);
});

test('incoming share remains in the inbox on import errors and preserves the source extension', () => {
  assert.match(inbox, /let originalName = URL\(fileURLWithPath: item\.name\)\.lastPathComponent/);
  const readerImport = inbox.split('func importToReader(')[1].split('func importToMusic(')[0];
  assert.match(readerImport, /try await library\.importFile\(from: source, sharingID: sharingID,\s*originalName: originalName, onOCRStatus: \{/);
  assert.doesNotMatch(readerImport, /copyItem|linkItem/);
  assert.match(inbox, /failures\.append/);
  assert.match(inbox, /permanecen en Recibidos/);
});
