package eu.chainfire.liveboot.shell;

import java.util.List;

public final class ScriptActionBatchSmokeTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static int verifyAndCount(List<ScriptParser.ScriptLine> items, int expectedStart) {
        for (ScriptParser.ScriptLine item : items) {
            String expectedText = "line-" + expectedStart;
            check(item != null && expectedText.equals(item.text),
                    "batch reordered, duplicated, or dropped action " + expectedStart);
            expectedStart++;
        }
        return expectedStart;
    }

    public static void main(String[] args) {
        ScriptParser.Session parser = new ScriptParser.Session();
        ScriptActionBatch batch = new ScriptActionBatch();
        int nextExpected = 0;
        int batches = 0;
        final int expected = 700_001;

        for (int i = 0; i < expected; i++) {
            ScriptParser.ScriptLine item = parser.parseLine("line-" + i);
            check(item != null, "ordinary line was dropped by parser");
            if (batch.wouldOverflow(item)) {
                int size = batch.size();
                int chars = batch.charCount();
                check(size > 0 && size <= ScriptActionBatch.MAX_LINES, "invalid pre-flush line count");
                check(chars <= ScriptActionBatch.MAX_CHARS, "pre-flush batch exceeded character budget");
                nextExpected = verifyAndCount(batch.drain(), nextExpected);
                batches++;
            }
            boolean full = batch.add(item);
            if (full) {
                int size = batch.size();
                int chars = batch.charCount();
                check(size > 0 && size <= ScriptActionBatch.MAX_LINES, "batch line cap exceeded");
                check(chars <= ScriptActionBatch.MAX_CHARS, "batch character cap exceeded");
                nextExpected = verifyAndCount(batch.drain(), nextExpected);
                batches++;
            }
        }
        if (!batch.isEmpty()) {
            nextExpected = verifyAndCount(batch.drain(), nextExpected);
            batches++;
        }
        check(nextExpected == expected, "batching dropped or duplicated actions: " + nextExpected);
        check(batches <= (expected / ScriptActionBatch.MAX_LINES) + 2, "too many handler batches");
        check(batches < 12_000, "batching did not materially reduce Handler handoffs: " + batches);

        // Four maximum-length lines must exactly fill the 256 KiB batch budget; a fifth must
        // trigger a flush rather than expanding the batch or silently losing an action.
        StringBuilder maximumLineBuilder = new StringBuilder(65_536);
        for (int i = 0; i < 65_536; i++) maximumLineBuilder.append('x');
        String maximumLine = maximumLineBuilder.toString();
        ScriptParser.Session longParser = new ScriptParser.Session();
        ScriptActionBatch byteBounded = new ScriptActionBatch();
        for (int i = 0; i < 4; i++) {
            ScriptParser.ScriptLine line = longParser.parseLine(maximumLine);
            check(line != null && line.text.length() == 65_536, "maximum-length line was altered");
            check(!byteBounded.wouldOverflow(line), "batch rejected a line inside the character budget");
            byteBounded.add(line);
        }
        check(byteBounded.charCount() == ScriptActionBatch.MAX_CHARS,
                "maximum character budget was not reached exactly");
        ScriptParser.ScriptLine fifth = longParser.parseLine(maximumLine);
        check(byteBounded.wouldOverflow(fifth), "fifth maximum-length line did not trigger a flush");
        check(byteBounded.drain().size() == 4, "character-bound flush did not preserve all four lines");
        check(!byteBounded.wouldOverflow(fifth), "line could not be accepted after the bounded flush");
        check(!byteBounded.add(fifth) && byteBounded.size() == 1,
                "post-flush action was not accepted as a bounded single-line batch");
        check(byteBounded.drain().size() == 1, "post-flush action was dropped");

        System.out.println("PASS: 700,001 actions kept exact order in " + batches
                + " bounded batches; 256 KiB character budget enforced");
    }
}
