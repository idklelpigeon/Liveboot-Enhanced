package eu.chainfire.libcfsurface.gl;

import java.util.ArrayList;
import java.util.List;

public class GLHelper {
    private static final List<Integer> drawY = new ArrayList<>();
    public void draw(GLPicture picture, int x, int y, int width, int height,
                     GLPicture.AlphaType type, float alpha) { drawY.add(y); }
    public static void resetDrawY() { drawY.clear(); }
    public static List<Integer> getDrawY() { return new ArrayList<>(drawY); }
}
