package eu.chainfire.liveboot.shell;

import java.util.ArrayList;
import java.util.List;

/** Bounded accumulator for consecutive text/progress actions. */
final class ScriptActionBatch {
    static final int MAX_LINES = 64;
    static final int MAX_CHARS = 262_144; // 256 Ki UTF-16 code units, independent of file size.

    private final ArrayList<ScriptParser.ScriptLine> mItems = new ArrayList<>(MAX_LINES);
    private int mChars;

    /** True when adding this action would exceed the bounded batch budget. */
    boolean wouldOverflow(ScriptParser.ScriptLine item) {
        if (item == null || mItems.isEmpty()) return false;
        int chars = item.text == null ? 0 : item.text.length();
        return mItems.size() >= MAX_LINES || mChars + chars > MAX_CHARS;
    }

    /** Adds one action and returns true when the caller should flush this batch. */
    boolean add(ScriptParser.ScriptLine item) {
        if (item == null) return false;
        int chars = item.text == null ? 0 : item.text.length();
        if (wouldOverflow(item)) throw new IllegalStateException("Flush batch before adding action");
        mItems.add(item);
        mChars += chars;
        return mItems.size() >= MAX_LINES || mChars >= MAX_CHARS;
    }

    boolean isEmpty() { return mItems.isEmpty(); }
    int size() { return mItems.size(); }
    int charCount() { return mChars; }

    List<ScriptParser.ScriptLine> drain() {
        ArrayList<ScriptParser.ScriptLine> result = new ArrayList<>(mItems);
        mItems.clear();
        mChars = 0;
        return result;
    }
}
