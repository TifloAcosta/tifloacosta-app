package com.tifloacosta.nativeprototype

import android.content.Context

/** Native backing store; call from the serialized settings worker.
 * A false commit result must be surfaced, not reported as saved. */
internal fun neuralPreferences(context:Context):ReaderNeuralPreferenceStore {
    val prefs=context.applicationContext.getSharedPreferences("native-reader-preferences",Context.MODE_PRIVATE)
    return ReaderNeuralPreferenceStore({key->prefs.all[key]},{key,value->
        val edit=prefs.edit()
        if(value==null)edit.remove(key) else edit.putString(key,value)
        edit.commit()
    })
}
