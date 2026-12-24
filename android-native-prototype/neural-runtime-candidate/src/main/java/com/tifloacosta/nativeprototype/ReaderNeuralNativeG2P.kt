package com.tifloacosta.nativeprototype

/** Single bundled JNI declaration shared by the independent Kokoro and Kitten
 * diagnostics. No downloaded executable or second JNI owner is introduced. */
internal object ReaderNeuralNativeG2P {
    init { System.loadLibrary("tiflo_neural_g2p") }
    external fun openNative(path:String):Long
    external fun inferNative(handle:Long,ids:LongArray):LongArray
    external fun closeNative(handle:Long)
}
