package eu.chainfire.liveboot.shell;

import android.graphics.Typeface;
import eu.chainfire.libcfsurface.gl.GLHelper;
import eu.chainfire.libcfsurface.gl.GLTextureManager;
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
        manager.draw();
        manager.destroy();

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
        System.out.println("PASS: renderer retained at most 3 visible rows for 1,000 updates and 65,536-character plain/multispan lines");
    }
}
