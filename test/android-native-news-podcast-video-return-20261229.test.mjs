import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const source = name => readFileSync(new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/' + name + '.kt', import.meta.url), 'utf8');

test('Actualidad multimedia respects navigation preference and retains scroll; direct audio is podcast playback', () => {
    const activity=source('NativePrototypeActivity');
    assert.match(activity,/val mediaListState = remember\(section, mediaIndex, mediaSourceIndex, mediaLanguageIndex\)/);
    assert.match(activity,/LazyColumn\(modifier = Modifier\.weight\(1f\), state = mediaListState\)/);
    assert.match(activity,/ReaderCompactChoice\([\s\S]{0,150}label = NativeNewsResourcesStrings\.get\(language, "contentType"\)/);
    assert.match(activity,/NativePodcastLibrary\(context\)\.saveEpisodeDetails\(episode\)[\s\S]*?NativeStreamPlaybackService\.start\(context, episode, podcast = true\)/);
});
test('explicit offline podcast playback fails closed when download disappears and preserves the same policy for retry', () => {
    const service=source('NativeStreamPlaybackService'), ui=source('NativeMediaAndDownloads');
    assert.match(ui,/playEpisode\(episode, localOnly = true\)/);
    assert.match(service,/require\(!podcastLocalOnly \|\| \(podcast && !podcastQueue && !onlineMusic && podcastUpcoming\.isEmpty\(\)\)\)/);
    assert.match(service,/\.putExtra\("podcastLocalOnly", podcastLocalOnly\)/);
    assert.match(service,/podcastLocalOnly = playingPodcast && !playingPodcastQueue && intent\.getBooleanExtra\("podcastLocalOnly", false\)/);
    assert.match(service,/NativePodcastPlaybackSource\.choose\(local != null, playingPodcast && podcastLocalOnly\)/);
    assert.match(service,/UNAVAILABLE -> error\("download unavailable"\)/);
});
test('private YouTube lists are retained only in the current in-memory authenticated visit', () => {
    const activity=source('NativePrototypeActivity'), collections=source('NativeYouTubeAccountCollections');
    assert.match(activity,/val accountCollectionsVisit = remember\(section, videoPage, account\.sessionGeneration, account\.authenticated\)/);
    assert.match(activity,/visit = accountCollectionsVisit/);
    assert.match(collections,/internal class NativeYouTubeAccountCollectionVisit/);
    assert.match(collections,/var results by visit\.results/);
    assert.match(collections,/var listState by visit\.listState/);
    assert.match(collections,/parentListState=listState/);
    assert.match(collections,/listState=parentListState/);
    assert.match(collections,/LazyColumn\(Modifier\.heightIn\(max=320\.dp\), state=listState\)/);
    assert.doesNotMatch(collections,/rememberSaveable|SharedPreferences/);
});
