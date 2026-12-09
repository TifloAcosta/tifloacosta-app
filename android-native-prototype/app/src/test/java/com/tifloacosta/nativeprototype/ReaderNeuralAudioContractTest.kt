package com.tifloacosta.nativeprototype

class ReaderNeuralAudioContractTest {
    @org.junit.Test fun contract() {
    val c=ReaderNeuralAudioContract
    val pcm=ReaderLocalPCM(1_440_044)
    pcm.append(floatArrayOf(0f,0.5f,-0.5f,0f)){false}
    val wav=pcm.finish{false}
    check(c.validate(wav)?.frames==4)
    check(c.validate(wav)?.duration==4.0/24000)
    for(offset in listOf(0,4,8,12,16,20,22,24,28,32,34,36,40)){
        val bad=wav.copyOf();bad[offset]=(bad[offset].toInt() xor 1).toByte()
        check(c.validate(bad)==null)
    }
    check(c.validate(wav.copyOf(wav.size-1))==null)
    check(c.validate(wav+byteArrayOf(0,0))==null)
    val silent=wav.copyOf();silent.fill(0,44)
    check(c.validate(silent)==null)
    check(c.validate(ByteArray(44))==null)
    println("Neural canonical WAV smoke passed")
}

}
