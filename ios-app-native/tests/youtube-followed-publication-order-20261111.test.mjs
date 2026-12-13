import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const screens = readFileSync(new URL('../Sources/NativeScreens.swift', import.meta.url), 'utf8');

test('Novedades mezclan canales por fecha ISO real antes de paginar', () => {
  assert.match(screens, /private static func publicationDate\(_ text: String\?\) -> Date\?/);
  assert.match(screens, /ISO8601DateFormatter\(\)/);
  assert.match(screens, /Self\.publicationDate\(\$0\.publishedAt\)/);
  assert.match(screens, /Self\.publicationDate\(\$1\.publishedAt\)/);
  const gather = screens.slice(screens.indexOf('private func gather()'), screens.indexOf('private func load(loadMore:', screens.indexOf('private func gather()')));
  assert.match(gather, /\.sorted/);
  assert.match(screens, /collected\.prefix\(visibleCount\)/);
});

test('VoiceOver recibe fecha publicada desde el título del vídeo', () => {
  assert.ok(screens.includes('NativeNewsMetadata.publication(video.publishedAt).map'));
  assert.match(screens, /Fecha de publicación no disponible/);
  assert.match(screens, /Publicado:/);
});

const news = readFileSync(new URL('../Sources/NativeNews.swift', import.meta.url), 'utf8');
test('refresh preserves valid channel results on failure and discards results outside the current channel scope', () => {
  const load = screens.split('private func load(loadMore: Bool = false, reloadSubscriptions: Bool = false)')[1].split('var body: some View')[0];
  assert.ok(load.includes('if previousChannelSignature != channelSignature'));
  assert.ok(load.includes('searches = searches.filter { targetIDs.contains($0.key) }'));
  assert.ok(load.includes('let store = loadMore ? (previous ?? NativeYouTubeSearchStore()) : NativeYouTubeSearchStore()'));
  assert.match(load, /if store.searchFailed \{[\s\S]*?return \(channel.title[\s\S]*?\}\s*searches\[channel.id\] = store/);
});
test('news detects official links in both body and summary and deduplicates by video ID', () => {
  const linked = news.split('static func linkedVideos(')[1].split('static func articleText(')[0];
  assert.ok(linked.includes('[item.body, item.summary].compactMap'));
  assert.ok(linked.includes('texts.flatMap'));
  assert.ok(linked.includes('seen.insert(video.id).inserted'));
});

test('followed updates wait for an in-flight subscription page and bound channel concurrency', () => {
  assert.ok(screens.includes('while account.subscriptionsBusy, ContinuousClock.now < deadline'));
  assert.ok(screens.includes('let missing = targets.filter { searches[$0.id] == nil }'));
  assert.ok(screens.includes('for (offset, channel) in pending.enumerated()'));
  assert.ok(screens.includes('let result = await consultChannel(channel, loadMore: loadMore, generation: generation, forceRefresh: reloadSubscriptions)'));
  assert.ok(screens.includes('if result.limited { break }'));
  assert.ok(screens.includes('Task.sleep(for: .milliseconds(350))'));
  assert.doesNotMatch(screens, /async let \w+ = consultChannel/);
  assert.match(screens, /if loadMore, previous != nil[\s\S]*?loadMore: true, recentUploads: true[\s\S]*?else \{[\s\S]*?recentUploads: true/);
  assert.ok(screens.includes('account.sessionGeneration'));
  assert.ok(screens.includes('!loading && !account.subscriptionsBusy && channels.isEmpty && message == nil'));
});


test('followed updates restore protected bounded metadata before network requests', () => {
  const cache = screens.split('enum NativeYouTubeUpdatesCache {')[1].split('private struct NativeYouTubeFollowedUpdatesScreen')[0];
  const screen = screens.split('private struct NativeYouTubeFollowedUpdatesScreen: View {')[1].split('// Una sola definición')[0];
  const player = readFileSync(new URL('../Sources/NativeYouTubePlayer.swift', import.meta.url), 'utf8');
  const account = readFileSync(new URL('../Sources/NativeYouTubeAccount.swift', import.meta.url), 'utf8');
  assert.match(cache, /\.cachesDirectory/);
  assert.match(cache, /\.atomic, \.completeFileProtection/);
  assert.match(cache, /metadataCurrent\(\$0\.metadataFetchedAt\)/);
  assert.match(cache, /prefix\(100\)/);
  assert.match(cache, /prefix\(500\)/);
  assert.match(cache, /description: ""/);
  assert.match(cache, /seen\.insert\(\$0\.id\)\.inserted/);
  assert.ok(screen.indexOf('snapshot = NativeYouTubeUpdatesCache.load') < screen.indexOf('await account.loadSubscriptions()'));
  assert.ok(screen.indexOf('gather()' , screen.indexOf('snapshot = NativeYouTubeUpdatesCache.load')) < screen.indexOf('await account.loadSubscriptions()'));
  assert.match(screen, /snapshot\.retain\(targetIDs\)/);
  assert.match(screen, /guard restoredScope == account\.updatesCacheScope/);
  assert.match(screen, /if store\.searchFailed \{[\s\S]*?return \(channel\.title[\s\S]*?snapshot\.record/);
  assert.match(screen, /Date\(\)\.timeIntervalSince\(\$0\) >= 300/);
  assert.match(player, /if !forceRefresh, let cacheKey/);
  assert.match(account, /SHA256\.hash\(data: Data\(credential\.utf8\)\)/);
  assert.match(account, /private func forget\(\) \{\s*NativeYouTubeUpdatesCache\.purgeAccounts\(\)/);
});
