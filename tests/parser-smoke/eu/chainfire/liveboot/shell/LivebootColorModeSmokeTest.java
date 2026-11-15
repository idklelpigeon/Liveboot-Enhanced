package eu.chainfire.liveboot.shell;

public final class LivebootColorModeSmokeTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        int original = 0xFF123456;
        check(LivebootColorMode.apply(ScriptParser.LIVEBOOT_ORIGINAL, original, 0) == original,
                "original mode did not preserve LiveBoot severity color");
        check(LivebootColorMode.apply(ScriptParser.LIVEBOOT_GREEN, original, 0) == 0xFF00FF00,
                "green mode did not force green");
        check(LivebootColorMode.apply(ScriptParser.LIVEBOOT_WHITE, original, 0) == 0xFFFFFFFF,
                "white mode did not force white");
        int n = LivebootColorMode.rainbowSize();
        check(n >= 5, "rainbow palette is unexpectedly small");
        for (int i = 0; i < n; i++) {
            int c = LivebootColorMode.apply(ScriptParser.LIVEBOOT_RAINBOW, original, i);
            check(c != original, "rainbow returned the input color");
            check(c == LivebootColorMode.apply(ScriptParser.LIVEBOOT_RAINBOW, original, i + n),
                    "rainbow sequence is not deterministic");
        }
        check(LivebootColorMode.apply(ScriptParser.LIVEBOOT_OFF, original, 0) == original,
                "off mode should not alter the passed-through color helper result");
        System.out.println("PASS: native, green, white and deterministic rainbow log-color modes");
    }
}
