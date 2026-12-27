package com.tifloacosta.nativeprototype;

/** Persistent presentation modes independent of speech engine and document position. */
public enum NativeReaderPresentation {
    VOICE(0), VISUAL(1), BRAILLE(2);

    public static final String PREFERENCE = "presentation.mode";
    public static final String BRAILLE_FOCUS = "braille.focus";
    public static final String BRAILLE_UNIT = "braille.unit";
    public final int id;
    NativeReaderPresentation(int id) { this.id = id; }

    public static NativeReaderPresentation fromStored(int id) {
        switch (id) {
            case 1: return VISUAL;
            case 2: return BRAILLE;
            default: return VOICE;
        }
    }

    public enum Focus { TITLE, PLAYBACK, TEXT }
    public Focus openingFocus(boolean explicitPlay, boolean playing, boolean hasText, boolean brailleFocus) {
        if (!hasText) return Focus.TITLE;
        if (explicitPlay || playing || this == VOICE) return Focus.PLAYBACK;
        if (this == BRAILLE && !brailleFocus) return Focus.TITLE;
        return Focus.TEXT;
    }

    public boolean resumePauseBookmark() { return this == VOICE; }
    public boolean continuousText() { return this == BRAILLE; }

    /** Bounded, adjacent UTF-16 windows: the cursor retains an exact book offset. */
    private static final int WINDOW_SIZE = 4096;
    public static final class Window {
        public final int start, end;
        Window(int start, int end) { this.start = start; this.end = end; }
    }

    public static int boundary(String text, int offset) {
        int p = Math.max(0, Math.min(text.length(), offset));
        if (p > 0 && p < text.length() &&
                Character.isLowSurrogate(text.charAt(p)) && Character.isHighSurrogate(text.charAt(p - 1))) {
            return p - 1;
        }
        return p;
    }

    public static Window window(String text, int offset) {
        if (text.isEmpty()) return new Window(0, 0);
        int p = boundary(text, offset);
        int page = Math.min(p, text.length() - 1) / WINDOW_SIZE;
        int start = boundary(text, page * WINDOW_SIZE);
        int end = boundary(text, (int) Math.min((long)(page + 1) * WINDOW_SIZE, text.length()));
        // A surrogate straddling a nominal boundary belongs to the later window.
        if (p >= end && end < text.length()) {
            start = end;
            end = boundary(text, (int) Math.min((long)(page + 2) * WINDOW_SIZE, text.length()));
        }
        return new Window(start, end);
    }
}
