import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = readFileSync(new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/NativeMediaAndDownloads.kt', import.meta.url), 'utf8');
const actions = source.slice(source.indexOf('fun episodeActions('), source.indexOf('    @Composable\n    fun PodcastEpisodeActionRow('));
const menu = source.slice(source.indexOf('episodeMenu?.let { menu ->'), source.indexOf('    if(libraryNotice.isNotBlank()) Text(libraryNotice'));
const row = source.slice(source.indexOf('fun PodcastEpisodeActionRow('), source.indexOf('episodeMenu?.let { menu ->'));

test('recent episodes provide one labelled focusable row and a long-press action menu', () => {
    assert.match(row, /combinedClickable\(/);
    assert.match(row, /role = Role.Button/);
    assert.match(row, /heightIn\(min = 48.dp\)/);
    assert.match(row, /onClick = \{ playEpisode\(episode, collection\) \}/);
    assert.match(row, /onLongClick = \{ episodeMenu = EpisodeMenu\(episode, collection, history\) \}/);
    assert.match(row, /semantics\(mergeDescendants = true\)/);
    assert.match(row, /Text\(episode.title,/);
    assert.doesNotMatch(row, /TextButton\(/);
});
test('menu and TalkBack actions share unchanged episode operations and availability checks', () => {
    assert.match(row, /val actions = episodeActions\(episode, collection, history\)/);
    assert.match(row, /CustomAccessibilityAction\(title\) \{ action\(\); true \}/);
    assert.match(menu, /episodeActions\(menu.episode, menu.collection, history = menu.history\).forEach/);
    assert.match(menu, /episodeMenu = null; action\(\)/);
    assert.match(actions, /playEpisode\(episode, collection\)/);
    assert.match(actions, /sharePodcastUrl\(episode.url\)/);
    assert.match(actions, /togglePending\(episode\)/);
    assert.match(actions, /if \(episode.url !in downloadingUrls\)/);
    assert.match(actions, /downloadEpisode\(episode\)/);
    assert.match(actions, /if \(episode.url !in queuedUrls\)/);
    assert.match(actions, /enqueue\(episode\)/);
    assert.match(actions, /library.toggleFavoriteEpisode\(episode.title, episode.url\)/);
    assert.match(actions, /favorites = library.favorites\(\)/);
});
