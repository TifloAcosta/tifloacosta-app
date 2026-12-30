package com.tifloacosta.nativeprototype

import android.content.Context

internal object NativeShazam {
    fun available(context: Context) = false
    suspend fun identify(context: Context, language: String, matching: suspend () -> Unit): NativeShazamMatch? =
        error("ShazamKit SDK is absent")
}
