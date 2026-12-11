import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read = file => readFileSync(new URL('../Sources/' + file, import.meta.url), 'utf8');
test('Destructive actions identify the item before deletion', () => {
  const downloads = read('NativeDownloads.swift');
  assert.ok(downloads.includes('MusicLocalized.format("¿Eliminar «%@»?", pendingDeletion?.title'));
  const inbox = read('NativeShareInbox.swift');
  assert.ok(inbox.includes('if inbox.activeReaderImportID != item.id { pendingDeletion = item }'));
  assert.ok(inbox.includes('MusicLocalized.format("¿Eliminar «%@»?", pendingDeletion?.name'));
  const cinema = read('NativeCinemaHistory.swift');
  assert.ok(cinema.includes('.swipeActions(allowsFullSwipe: false)'));
  assert.ok(cinema.includes('pendingRemoval = recent; confirm = true'));
  assert.ok(cinema.includes('Button("Eliminar del historial", role: .destructive) { store.remove(recent.id)'));
  const activity = read('NativeReadingActivityScreen.swift');
  assert.ok(activity.includes('pendingItem = item; confirmClear = true'));
  assert.ok(activity.includes('labels[0] + " · " + pendingItem.title'));
  for (const scope of ['true', 'false']) {
    assert.ok(activity.includes('pendingItem = nil; sectionOnly = ' + scope + '; confirmClear = true'));
  }
  assert.ok(activity.includes('.confirmationDialog(Text(verbatim: scopeTitle), isPresented: $confirmClear'));
  assert.ok(activity.includes('sectionCount'));
  assert.ok(activity.includes('activity.recentlyRead.count'));
  assert.ok(activity.includes('Lecturas de Actualidad') && activity.includes('Lecturas de Recursos'));
  const dialog = activity.slice(activity.indexOf('.confirmationDialog('));
  assert.ok(dialog.includes('role: .destructive'));
  assert.ok(dialog.includes('role: .cancel'));
  assert.ok(dialog.includes('activity.removeFromHistory(kind: kind, item: pendingItem)'));
  assert.ok(dialog.includes('else if sectionOnly { failed = !activity.removeFromHistory(kind: kind) }'));
  assert.ok(dialog.includes('else { activity.clearHistory();'));
  assert.doesNotMatch(activity.split('.confirmationDialog(')[0], /activity\.(?:clearHistory|removeFromHistory)\(/);
});
