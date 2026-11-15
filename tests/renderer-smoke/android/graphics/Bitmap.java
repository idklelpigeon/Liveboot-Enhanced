package android.graphics;

public class Bitmap {
    public enum Config { ARGB_8888 }
    private final int width;
    private final int height;
    private boolean recycled;
    private Bitmap(int width, int height) { this.width = width; this.height = height; }
    public static Bitmap createBitmap(int width, int height, Config config) {
        return new Bitmap(width, height);
    }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public boolean isRecycled() { return recycled; }
    public void recycle() { recycled = true; }
}
