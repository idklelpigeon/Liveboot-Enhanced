package eu.chainfire.liveboot.shell;

/**
 * Small allocation-free easing helpers for the image-only OpenGL transition path.
 *
 * <p>A quintic smoothstep curve starts and ends with zero velocity and acceleration, avoiding
 * the linear-looking opacity jumps common in short boot animations. Durations are supplied by
 * the parser/settings layer and are already bounded to a maximum of ten seconds.
 */
final class ImageFade {
    private ImageFade() { }

    static float fadeIn(long elapsedMs, int durationMs) {
        if (durationMs <= 0) return 1.0f;
        return easeInOut(normalizedProgress(elapsedMs, durationMs));
    }

    static float fadeOut(long elapsedMs, int durationMs) {
        if (durationMs <= 0) return 0.0f;
        return 1.0f - easeInOut(normalizedProgress(elapsedMs, durationMs));
    }

    static float normalizedProgress(long elapsedMs, int durationMs) {
        if (elapsedMs <= 0L) return 0.0f;
        if (durationMs <= 0 || elapsedMs >= durationMs) return 1.0f;
        return (float) elapsedMs / (float) durationMs;
    }

    /** Quintic smootherstep: 6t^5 - 15t^4 + 10t^3, clamped to [0,1]. */
    static float easeInOut(float progress) {
        float t = Math.max(0.0f, Math.min(1.0f, progress));
        return t * t * t * (t * (t * 6.0f - 15.0f) + 10.0f);
    }
}
