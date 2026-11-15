package eu.chainfire.liveboot.shell;

public final class ImageFadeSmokeTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void closeTo(float actual, float expected, float tolerance, String message) {
        check(Math.abs(actual - expected) <= tolerance,
                message + " (actual=" + actual + ", expected=" + expected + ")");
    }

    public static void main(String[] args) {
        closeTo(ImageFade.fadeIn(0L, 1000), 0.0f, 0.0001f, "fade-in start must be transparent");
        closeTo(ImageFade.fadeIn(500L, 1000), 0.5f, 0.0001f, "fade-in midpoint should be half opacity");
        closeTo(ImageFade.fadeIn(1000L, 1000), 1.0f, 0.0001f, "fade-in end must be opaque");
        closeTo(ImageFade.fadeOut(0L, 1000), 1.0f, 0.0001f, "fade-out start must be opaque");
        closeTo(ImageFade.fadeOut(500L, 1000), 0.5f, 0.0001f, "fade-out midpoint should be half opacity");
        closeTo(ImageFade.fadeOut(1000L, 1000), 0.0f, 0.0001f, "fade-out end must be transparent");
        closeTo(ImageFade.fadeIn(50L, 0), 1.0f, 0.0001f, "zero-duration fade-in should be immediate");
        closeTo(ImageFade.fadeOut(50L, 0), 0.0f, 0.0001f, "zero-duration fade-out should be immediate");

        float previousIn = -1.0f;
        float previousOut = 2.0f;
        for (int elapsed = 0; elapsed <= 1000; elapsed += 10) {
            float in = ImageFade.fadeIn(elapsed, 1000);
            float out = ImageFade.fadeOut(elapsed, 1000);
            check(in >= previousIn, "fade-in curve must be monotonic");
            check(out <= previousOut, "fade-out curve must be monotonic");
            previousIn = in;
            previousOut = out;
        }

        // Quintic smootherstep has a gentler beginning/end than a linear opacity ramp.
        check(ImageFade.fadeIn(100L, 1000) < 0.02f, "fade-in easing is too abrupt near its start");
        check(ImageFade.fadeOut(900L, 1000) < 0.02f, "fade-out easing is too abrupt near its end");
        System.out.println("PASS: image fade timing, endpoints, no-animation mode, monotonicity, and smooth easing");
    }
}
