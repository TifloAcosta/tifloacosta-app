package com.tifloacosta.nativeprototype

/** Serialized adapter. No fallback or network provider. The factory binds
 * the exact approved voice and closes partially opened resources on failure. */
internal class ReaderNeuralSynthesis<L:Any,H:Any>(
    acquire:(ReaderNeuralReadingGate.Choice)->L?, release:(L)->Unit,
    private val render:(H,String,()->Boolean)->ByteArray,
    private val shutdown:(H)->Unit
) {
    enum class Reason { EMPTY_TEXT, CANCELLED, INVALID_AUDIO }
    class Failure(val reason:Reason):Exception(reason.name)
    data class Audio(val wav:ByteArray,val frames:Int)
    private val session=ReaderNeuralSession<L,H>(acquire,release)
    fun open(decision:ReaderNeuralReadingGate.Decision,factory:(L)->H)=session.open(decision,factory)
    fun openRecoverable(decision:ReaderNeuralReadingGate.Decision,
                        factory:(L)->ReaderNeuralSession.OpenResult<H>)=session.openRecoverable(decision,factory)
    fun synthesize(text:String,cancelled:()->Boolean):Audio {
        if(text.isBlank())throw Failure(Reason.EMPTY_TEXT)
        if(cancelled())throw Failure(Reason.CANCELLED)
        val wav=session.withHandle{render(it,text,cancelled)}
        if(cancelled())throw Failure(Reason.CANCELLED)
        val clip=ReaderNeuralAudioContract.validate(wav)?:throw Failure(Reason.INVALID_AUDIO)
        return Audio(wav,clip.frames)
    }
    fun close()=session.close(shutdown)
}
