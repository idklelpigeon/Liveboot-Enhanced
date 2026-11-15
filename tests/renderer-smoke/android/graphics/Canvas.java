package android.graphics;

public class Canvas {
    private static int drawRectCount;
    public Canvas(Bitmap bitmap) { }
    public void drawRect(float left, float top, float right, float bottom, Paint paint) { drawRectCount++; }
    public void drawText(String text, float x, float y, Paint paint) { }
    public static void resetDrawRectCount() { drawRectCount = 0; }
    public static int getDrawRectCount() { return drawRectCount; }
}
