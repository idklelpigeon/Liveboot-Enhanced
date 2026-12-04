package android.graphics;

import java.util.ArrayList;
import java.util.List;

public class Canvas {
    private static int drawRectCount;
    private static final List<String> drawnTexts = new ArrayList<>();
    private static final List<Float> drawnTextY = new ArrayList<>();
    private static float[] lastClipRect;
    public Canvas(Bitmap bitmap) { }
    public void drawRect(float left, float top, float right, float bottom, Paint paint) { drawRectCount++; }
    public boolean clipRect(float left, float top, float right, float bottom) {
        lastClipRect = new float[] { left, top, right, bottom };
        return true;
    }
    public void drawText(String text, float x, float y, Paint paint) {
        drawnTexts.add(text);
        drawnTextY.add(y);
    }
    public static void resetDrawRectCount() { drawRectCount = 0; }
    public static int getDrawRectCount() { return drawRectCount; }
    public static void resetDrawTexts() {
        drawnTexts.clear();
        drawnTextY.clear();
        lastClipRect = null;
    }
    public static float[] getLastClipRect() {
        return lastClipRect == null ? null : lastClipRect.clone();
    }
    public static List<String> getDrawnTexts() { return new ArrayList<>(drawnTexts); }
    public static List<Float> getDrawnTextY() { return new ArrayList<>(drawnTextY); }
}
