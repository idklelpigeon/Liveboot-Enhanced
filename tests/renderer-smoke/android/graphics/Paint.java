package android.graphics;

public class Paint {
    public enum Style { FILL }
    public static class FontMetrics { public float ascent = -0.8f; public float descent = 0.2f; }
    private float textSize = 1.0f;
    private int color;
    public void setAntiAlias(boolean value) { }
    public void setSubpixelText(boolean value) { }
    public void setTypeface(Typeface typeface) { }
    public void setTextSize(float value) { textSize = value; }
    public float getTextSize() { return textSize; }
    public FontMetrics getFontMetrics() { return new FontMetrics(); }
    public void setColor(int value) { color = value; }
    public int getColor() { return color; }
    public void setStyle(Style style) { }
    public void setShadowLayer(float radius, float dx, float dy, int color) { }
    public float measureText(String text) { return text == null ? 0 : text.length(); }
    public int breakText(String text, int start, int end, boolean measureForwards,
                         float maxWidth, float[] measuredWidth) {
        return Math.max(0, Math.min(end - start, (int) Math.floor(maxWidth)));
    }
    public int getTextWidths(String text, int start, int end, float[] widths) {
        int count = end - start;
        for (int i = 0; i < count; i++) widths[i] = 1.0f;
        return count;
    }
}
