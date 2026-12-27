package com.tifloacosta.nativeprototype

/**
 * Music focus interruptions must not turn a transient system request into a
 * user pause. The service keeps the playback lease while waiting for focus.
 * This state machine is driven on the service's main thread.
 */
internal class NativeMusicAudioFocusPolicy {
    enum class Change { CAN_DUCK, TRANSIENT_LOSS, GAIN, LOSS }
    enum class Action { NONE, DUCK, SUSPEND, RESTORE_VOLUME, RESUME, STOP }

    var waitingForGain = false
        private set
    var ducked = false
        private set

    fun change(change: Change, playbackRequested: Boolean, ownsPlayback: Boolean): Action {
        if (!ownsPlayback) {
            cancel()
            return Action.NONE
        }
        return when (change) {
            Change.CAN_DUCK -> {
                if (!playbackRequested || waitingForGain || ducked) Action.NONE
                else {
                    ducked = true
                    Action.DUCK
                }
            }
            Change.TRANSIENT_LOSS -> {
                if (!playbackRequested || waitingForGain) Action.NONE
                else {
                    waitingForGain = true
                    Action.SUSPEND
                }
            }
            Change.GAIN -> {
                val action = when {
                    waitingForGain && playbackRequested -> Action.RESUME
                    ducked -> Action.RESTORE_VOLUME
                    else -> Action.NONE
                }
                cancel()
                action
            }
            Change.LOSS -> {
                cancel()
                Action.STOP
            }
        }
    }

    fun cancel() {
        waitingForGain = false
        ducked = false
    }
}
