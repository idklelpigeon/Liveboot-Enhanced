package eu.chainfire.liveboot.shell;

import android.graphics.Typeface;
import eu.chainfire.libcfsurface.gl.GLHelper;
import eu.chainfire.libcfsurface.gl.GLTextureManager;
import java.util.Collections;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class SpanTextManagerSmokeTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static int visibleRows(SpanTextManager manager) throws Exception {
        Field field = SpanTextManager.class.getDeclaredField("mLines");
        field.setAccessible(true);
        return ((java.util.Deque<?>) field.get(manager)).size();
    }

    private static int retainedRowLimit(SpanTextManager manager) throws Exception {
        Field field = SpanTextManager.class.getDeclaredField("mLineCount");
        field.setAccessible(true);
        return field.getInt(manager);
    }

    private static String repeated(char c, int count) {
        char[] chars = new char[count];
        Arrays.fill(chars, c);
        return new String(chars);
    }

    public static void main(String[] args) throws Exception {
        SpanTextManager manager = new SpanTextManager(new GLTextureManager(), new GLHelper(),
                8, 3, 1, Typeface.MONOSPACE, 1, false);

        ArrayList<List<TextSpan>> batch = new ArrayList<>();
        for (int i = 0; i < 1_000; i++) batch.add(TextSpan.single("row-" + i, 0xFFFFFFFF));
        manager.addAll(batch, true);
        check(visibleRows(manager) <= 3, "batch append retained more than the visible row count");

        // Exercise the ordinary one-color wrapping path with the maximum accepted line size.
        manager.add(TextSpan.single(repeated('x', 65_536), 0xFFFFFFFF), true);
        check(visibleRows(manager) <= 3, "long plain line materialized off-screen wrapped rows");

        // Exercise the multi-span/highlight path, which previously created one object per wrapped
        // row before trimming. Only the final screen window may be retained after the append.
        List<TextSpan> highlighted = Arrays.asList(
                new TextSpan(repeated('a', 32_768), 0xFFFF0000),
                new TextSpan(repeated('b', 32_768), 0xFF00FF00));
        manager.add(highlighted, true);
        check(visibleRows(manager) <= 3, "long multi-span line materialized off-screen wrapped rows");

        manager.add(TextSpan.single(repeated('z', 65_536), 0xFFFFFFFF), false);
        check(visibleRows(manager) <= 3, "non-wrapping long line exceeded visible row count");
        android.graphics.Canvas.resetDrawTexts();
        manager.draw();
        float[] clip = android.graphics.Canvas.getLastClipRect();
        check(clip != null && clip[0] == 1.0f && clip[2] == 7.0f,
                "rendered text was not clipped to the wrapper's horizontal content bounds");
        manager.destroy();

        // Bottom mode preserves the original behavior: newest row sits at the bottom edge.
        SpanTextManager bottom = new SpanTextManager(new GLTextureManager(), new GLHelper(),
                100, 31, 10, Typeface.MONOSPACE, 8, false);
        bottom.add("oldest", 0xFFFFFFFF, true);
        bottom.add("newest", 0xFFFFFFFF, true);
        android.graphics.Canvas.resetDrawTexts();
        GLHelper.resetDrawY();
        bottom.draw();
        check(android.graphics.Canvas.getDrawnTexts().equals(Arrays.asList("newest", "oldest")),
                "bottom mode changed chronological placement");
        check(GLHelper.getDrawY().equals(Arrays.asList(21, 11)),
                "bottom mode did not anchor the newest row at the bottom");
        check(retainedRowLimit(bottom) == 3,
                "renderer retained a partially clipped row for a 31px/10px display");

        // Top mode starts with the oldest row at the top and puts new rows below it.
        bottom.clear();
        bottom.setScrollFromTop(true);
        bottom.add("oldest", 0xFFFFFFFF, true);
        bottom.add("newest", 0xFFFFFFFF, true);
        android.graphics.Canvas.resetDrawTexts();
        GLHelper.resetDrawY();
        bottom.draw();
        check(android.graphics.Canvas.getDrawnTexts().equals(Arrays.asList("oldest", "newest")),
                "top mode did not render chronological rows top-to-bottom");
        check(GLHelper.getDrawY().equals(Arrays.asList(0, 10)),
                "top mode did not anchor the first row at the top");

        // A real clear must not leave a screenful of directional blank rows in front of the next
        // log entry, otherwise top mode's first [liveboot] line would appear at the bottom.
        bottom.clear();
        bottom.add("after-clear", 0xFFFFFFFF, true);
        android.graphics.Canvas.resetDrawTexts();
        GLHelper.resetDrawY();
        bottom.draw();
        check(android.graphics.Canvas.getDrawnTexts().equals(Collections.singletonList("after-clear")),
                "clear retained stale rows or hid the first line");
        check(GLHelper.getDrawY().equals(Collections.singletonList(0)),
                "top mode did not restart from the top after clear");

        // Once the screen is full, top mode removes the oldest row and keeps chronological
        // order from the top edge down. This is the key distinction from bottom-up LiveBoot.
        bottom.clear();
        bottom.add("overflow-1", 0xFFFFFFFF, true);
        bottom.add("overflow-2", 0xFFFFFFFF, true);
        bottom.add("overflow-3", 0xFFFFFFFF, true);
        bottom.add("overflow-4", 0xFFFFFFFF, true);
        android.graphics.Canvas.resetDrawTexts();
        GLHelper.resetDrawY();
        bottom.draw();
        check(android.graphics.Canvas.getDrawnTexts().equals(
                        Arrays.asList("overflow-2", "overflow-3", "overflow-4")),
                "top mode did not evict the oldest row after overflow");
        check(GLHelper.getDrawY().equals(Arrays.asList(0, 10, 20)),
                "top mode overflow did not scroll new rows downward from the top edge");

        // Bottom mode must retain its original newest-at-bottom behavior under the same overflow.
        bottom.clear();
        bottom.setScrollFromTop(false);
        bottom.add("overflow-1", 0xFFFFFFFF, true);
        bottom.add("overflow-2", 0xFFFFFFFF, true);
        bottom.add("overflow-3", 0xFFFFFFFF, true);
        bottom.add("overflow-4", 0xFFFFFFFF, true);
        android.graphics.Canvas.resetDrawTexts();
        GLHelper.resetDrawY();
        bottom.draw();
        check(android.graphics.Canvas.getDrawnTexts().equals(
                        Arrays.asList("overflow-4", "overflow-3", "overflow-2")),
                "bottom mode did not retain newest rows in reverse draw order");
        check(GLHelper.getDrawY().equals(Arrays.asList(21, 11, 1)),
                "bottom mode overflow changed the original bottom anchor");

        // [fill] is deliberately different from [clear]: it appends one viewport of blank rows,
        // pushing the old content away while preserving the direction used by subsequent rows.
        bottom.setScrollFromTop(true);
        bottom.clear();
        bottom.add("fill-old-1", 0xFFFFFFFF, true);
        bottom.add("fill-old-2", 0xFFFFFFFF, true);
        bottom.add("fill-old-3", 0xFFFFFFFF, true);
        bottom.fill();
        android.graphics.Canvas.resetDrawTexts();
        GLHelper.resetDrawY();
        bottom.draw();
        check(android.graphics.Canvas.getDrawnTexts().isEmpty(),
                "top mode fill did not push old content out of the viewport");
        bottom.add("after-fill", 0xFFFFFFFF, true);
        android.graphics.Canvas.resetDrawTexts();
        GLHelper.resetDrawY();
        bottom.draw();
        check(android.graphics.Canvas.getDrawnTexts().equals(Collections.singletonList("after-fill")),
                "top mode did not append new content after fill rows");
        check(GLHelper.getDrawY().equals(Collections.singletonList(20)),
                "top mode did not preserve fill rows ahead of subsequent content");

        bottom.setScrollFromTop(false);
        bottom.clear();
        bottom.add("fill-old", 0xFFFFFFFF, true);
        bottom.fill();
        android.graphics.Canvas.resetDrawTexts();
        GLHelper.resetDrawY();
        bottom.draw();
        check(android.graphics.Canvas.getDrawnTexts().isEmpty(),
                "bottom mode fill did not push old content out of the viewport");
        bottom.add("bottom-after-fill", 0xFFFFFFFF, true);
        android.graphics.Canvas.resetDrawTexts();
        GLHelper.resetDrawY();
        bottom.draw();
        check(android.graphics.Canvas.getDrawnTexts().equals(Collections.singletonList("bottom-after-fill")),
                "bottom mode did not append new content after fill rows");
        check(GLHelper.getDrawY().equals(Collections.singletonList(21)),
                "bottom mode did not preserve its bottom anchor after fill");
        bottom.destroy();

        // A script can turn the background on/off per logical line. The background follows
        // wrapped rows and does not leak to neighboring rows.
        SpanTextManager perLine = new SpanTextManager(new GLTextureManager(), new GLHelper(),
                8, 4, 1, Typeface.MONOSPACE, 1, false);
        ArrayList<List<TextSpan>> rows = new ArrayList<>();
        rows.add(TextSpan.single("no background", 0xFFFFFFFF));
        rows.add(TextSpan.single("background on", 0xFFFFFFFF));
        rows.add(TextSpan.single("background off", 0xFFFFFFFF));
        perLine.addAll(rows, new boolean[] { false, true, false }, true);
        android.graphics.Canvas.resetDrawRectCount();
        perLine.draw();
        check(android.graphics.Canvas.getDrawRectCount() > 0,
                "per-line background flag did not draw any background rectangles");
        perLine.destroy();
        System.out.println("PASS: bounded renderer, long-line wrapping, full-row clipping, top/bottom flow, clear behavior and content-sized backgrounds");
    }
}
