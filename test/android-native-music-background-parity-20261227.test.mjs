import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = name => readFileSync(new URL('../android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype/'+name, import.meta.url), 'utf8');
const service = read('NativeStreamPlaybackService.kt');
const transport = read('NativeMusicTransport.kt');
const policy = read('NativeMusicAudioFocusPolicy.kt');
const between = (start,end) => service.slice(service.indexOf(start),service.indexOf(end,service.indexOf(start)+1));
test('completed local track retains its existing foreground and focus lease only with active ownership',()=>{
    const advance = between('private fun moveMusic(', 'private fun openCinemaPart(');
    const open = between('private fun openMusic(', 'private fun moveMusic(');
    assert.match(advance,/completed && state\.value\.playing && focusHeld && NativePlaybackOwner\.arbiter\.owns\(lease\)/);
    assert.match(advance,/openMusic\(id, keepPlaybackLease = retainLease\)/);
    assert.match(open,/if \(!keepPlaybackLease\) pause\(\) else \{/);
    assert.match(open,/releasePlayer\(\)[\s\S]*?showForeground\(\)[\s\S]*?prepare\(\)/);
});
test('focus interruption during automatic preparation preserves intent and reapplies duck volume',()=>{
    assert.match(service,/musicFocus\.change\(event, state\.value\.playing \|\| pendingPlay,/);
    assert.match(service,/if \(prepared && !setMusicDucked\(true\)\) pause\(\)/);
    assert.match(between('private fun suspendMusicForFocus(', 'private val noisy'),/if \(pendingPlay && !state\.value\.playing\) \{[\s\S]*?updateNotification\(\)[\s\S]*?return/);
    assert.match(between('private fun play()', 'private fun applyPodcastSpeed'),/setMusicDucked\(musicFocus\.ducked\)/);
    assert.match(between('private fun updateNotification()', 'override fun onDestroy'),/!holdMusicForeground/);
    assert.match(policy,/var ducked = false\s+private set/);
});
test('music transport keeps essential controls outside the collapsed playback options',()=>{
    assert.match(transport,/rememberSaveable \{ mutableStateOf\(false\) \}/);
    assert.match(transport,/Text\(t\("options"\)\)/);
    assert.match(transport,/stateDescription = t\(if \(showOptions\) "expanded" else "collapsed"\)/);
    const options = transport.slice(transport.indexOf('if (showOptions) {'), transport.indexOf('internal fun NativeMusicEqDialog'));
    for (const token of ['jumpMusic(context, false)','jumpMusic(context, true)','shuffle(context)','repeat(context)','setMusicSleep(context, 15)','setMusicSleep(context, 30)','setMusicSleep(context, 0)','showEq = true','Slider(']) assert.ok(options.includes(token),token);
    assert.match(transport,/NativeStreamPlaybackService\.stop\(context\)/);
});
test('local music sleep is service-owned, independent of podcasts, and checked before further playback',()=>{
    assert.match(service,/musicSleepDeadline = MutableStateFlow\(0L\)/);
    assert.match(service,/MUSIC_SLEEP -> if \(state\.value\.musicId\.isNotBlank\(\)\) scheduleMusicSleep/);
    assert.match(service,/musicSleepDeadline\.value = SystemClock\.elapsedRealtime\(\) \+ delayMillis/);
    assert.match(between('private fun play()', 'private fun applyPodcastSpeed'),/if \(expireMusicSleep\(\)\) return/);
    assert.match(between('private fun moveMusic(', 'private fun openCinemaPart('),/if \(expireMusicSleep\(\)\) return/);
    assert.match(between('private fun stop()', 'private fun command'),/cancelMusicSleep\(\)/);
    assert.match(between('override fun onDestroy()', 'super.onDestroy()'),/cancelMusicSleep\(\)/);
});

test('local preparation has a bounded wake lock and releases it on success, pause and failure',()=>{
    assert.match(service,/newWakeLock\(PowerManager\.PARTIAL_WAKE_LOCK, "\$packageName:MusicPreparation"\)/);
    assert.match(service,/lock\.acquire\(35_000L\)/);
    assert.match(between('private fun openMusic(', 'private fun moveMusic('),/holdMusicPreparationWakeLock\(\)\s*releasePlayer\(\)/);
    assert.match(between('candidate.setOnPreparedListener', 'candidate.setOnCompletionListener'),/releaseMusicPreparationWakeLock\(\)/);
    assert.match(between('private fun pause()', 'private fun seek('),/releaseMusicPreparationWakeLock\(\)/);
    assert.match(between('private fun fail(', 'private fun stop('),/releaseMusicPreparationWakeLock\(\)/);
    assert.match(service,/candidate\.setWakeMode\(applicationContext, PowerManager\.PARTIAL_WAKE_LOCK\)/);
});
