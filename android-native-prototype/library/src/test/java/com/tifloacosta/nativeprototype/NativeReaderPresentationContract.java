package com.tifloacosta.nativeprototype;

/** Executable contract for the policy used by the native settings and document. */
public final class NativeReaderPresentationContract {
    private static void equal(Object expected, Object actual, String message) {
        if (!expected.equals(actual)) throw new AssertionError(message + ": expected " + expected + ", got " + actual);
    }
    public static void verify() {
        equal(NativeReaderPresentation.VOICE, NativeReaderPresentation.fromStored(0), "legacy default");
        equal(NativeReaderPresentation.VISUAL, NativeReaderPresentation.fromStored(1), "Visual survives reopening");
        equal(NativeReaderPresentation.BRAILLE, NativeReaderPresentation.fromStored(2), "Braille survives reopening");
        equal(NativeReaderPresentation.VOICE, NativeReaderPresentation.fromStored(-1), "invalid setting fallback");
        equal(NativeReaderPresentation.VOICE, NativeReaderPresentation.fromStored(9), "invalid setting fallback");
        equal(NativeReaderPresentation.Focus.PLAYBACK, NativeReaderPresentation.VOICE.openingFocus(false, false, true, true), "Voice opens on playback");
        equal(NativeReaderPresentation.Focus.TEXT, NativeReaderPresentation.VISUAL.openingFocus(false, false, true, false), "Visual opens on text");
        equal(NativeReaderPresentation.Focus.TEXT, NativeReaderPresentation.BRAILLE.openingFocus(false, false, true, true), "Braille restores text focus");
        equal(NativeReaderPresentation.Focus.TITLE, NativeReaderPresentation.BRAILLE.openingFocus(false, false, true, false), "Braille focus preference honored");
        equal(NativeReaderPresentation.Focus.PLAYBACK, NativeReaderPresentation.BRAILLE.openingFocus(true, false, true, true), "explicit play retains playback focus");
        equal(NativeReaderPresentation.Focus.PLAYBACK, NativeReaderPresentation.VISUAL.openingFocus(false, true, true, true), "active playback is not interrupted");
        equal(NativeReaderPresentation.Focus.TITLE, NativeReaderPresentation.VISUAL.openingFocus(false, false, false, true), "no text has a focus fallback");
        equal(NativeReaderPresentation.Focus.TITLE, NativeReaderPresentation.VOICE.openingFocus(false, false, false, true), "empty OCR candidate never focuses disabled playback");
        equal(true, NativeReaderPresentation.VOICE.resumePauseBookmark(), "voice pause mark resumes");
        equal(false, NativeReaderPresentation.VISUAL.resumePauseBookmark(), "visual pause mark is silent");
        equal(false, NativeReaderPresentation.BRAILLE.resumePauseBookmark(), "braille pause mark is silent");
        equal(false, NativeReaderPresentation.VOICE.continuousText(), "voice uses existing excerpt");
        equal(false, NativeReaderPresentation.VISUAL.continuousText(), "visual uses text presentation");
        equal(true, NativeReaderPresentation.BRAILLE.continuousText(), "braille uses cursor-selectable text");

        String text = "a".repeat(4095) + "\ud83d\ude00" + "b".repeat(4095) + "end";
        NativeReaderPresentation.Window first = NativeReaderPresentation.window(text, 0);
        equal(0, first.start, "first window starts at first character");
        equal(4095, first.end, "window does not split a surrogate pair");
        NativeReaderPresentation.Window next = NativeReaderPresentation.window(text, first.end);
        equal(first.end, next.start, "next window continues without a gap");
        equal(8192, next.end, "second window has a stable end");
        equal(4095, NativeReaderPresentation.window(text, 4096).start, "offset inside surrogate maps to its page");
        equal(4095, NativeReaderPresentation.boundary(text, 4096), "offset snaps to Unicode boundary");
        equal(8192, NativeReaderPresentation.window(text, text.length()).start, "end-of-document remains on final window");
        equal(text.length(), NativeReaderPresentation.window(text, text.length()).end, "last code unit included");
        equal(0, NativeReaderPresentation.window("", 100).end, "empty document");
        equal(0, NativeReaderPresentation.window(text, -5).start, "negative offset is safe");
        equal(8192, NativeReaderPresentation.window(text, Integer.MAX_VALUE).start, "oversized offset restores last window");
    }
    public static void main(String[] args) {
        verify();
        System.out.println("NativeReaderPresentation: 30 behavioral assertions passed");
    }
}
