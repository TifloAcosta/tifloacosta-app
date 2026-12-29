package com.tifloacosta.nativeprototype

import com.atilika.kuromoji.ipadic.Tokenizer

/** Local dictionary frontend: the same tokenizer and pronunciation mapping
 * verified in the five-voice Japanese probe. Instantiate only on first use,
 * never at app startup or when listing the voices. */
internal class ReaderNeuralAndroid18JapaneseTokenizer {
    private val tokenizer by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { Tokenizer() }
    @Synchronized
    fun tokenize(text:String):List<ReaderNeuralKokoroJapaneseFrontend.Token> =
        tokenizer.tokenize(text).map { token ->
            ReaderNeuralKokoroJapaneseFrontend.Token(token.surface,token.pronunciation)
        }
}
