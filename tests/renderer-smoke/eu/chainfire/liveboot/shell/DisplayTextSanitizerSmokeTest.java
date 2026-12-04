package eu.chainfire.liveboot.shell;

public final class DisplayTextSanitizerSmokeTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        String plain = "ordinary LiveBoot line";
        check(DisplayTextSanitizer.sanitize(plain) == plain,
                "plain printable rows should retain the zero-allocation fast path");
        check("boot    ready".equals(DisplayTextSanitizer.sanitize("boot\tready")),
                "tabs were not expanded to deterministic four-column stops");
        check("hello world".equals(DisplayTextSanitizer.sanitize("hello\rworld")),
                "carriage return did not become a visible separator");
        check("ERROR ok".equals(DisplayTextSanitizer.sanitize("\u001B[31mERROR\u001B[0m ok")),
                "ANSI CSI escape sequences were not removed");
        check("ERROR ok".equals(DisplayTextSanitizer.sanitize("\u009B31mERROR\u009B0m ok")),
                "8-bit ANSI CSI escape sequences were not removed");
        check("text".equals(DisplayTextSanitizer.sanitize("\u001B(Btext")),
                "ESC sequence with intermediate and final bytes was not removed");
        check("text".equals(DisplayTextSanitizer.sanitize("\u001B7text")),
                "two-byte ESC sequence was not removed");
        check("title".equals(DisplayTextSanitizer.sanitize("\u001B]0;terminal title\u0007title")),
                "ANSI OSC escape sequence was not removed");
        check("title".equals(DisplayTextSanitizer.sanitize("\u001B]0;terminal title\u001B\\title")),
                "ESC-prefixed OSC did not stop at ESC-backslash string terminator");
        check("title".equals(DisplayTextSanitizer.sanitize("\u001B]0;terminal title\u009Ctitle")),
                "ESC-prefixed OSC did not stop at the 8-bit string terminator");
        check("titlesuffix".equals(DisplayTextSanitizer.sanitize("\u001BPignored\u009Ctitlesuffix")),
                "DCS control string did not stop at the 8-bit string terminator");
        check("titlesuffix".equals(DisplayTextSanitizer.sanitize("\u009Dignored\u001B\\titlesuffix")),
                "8-bit OSC did not stop at ESC-backslash string terminator");
        check("kept".equals(DisplayTextSanitizer.sanitize("\u009Fignored\u009Ckept")),
                "8-bit APC control string did not stop at the 8-bit string terminator");
        check("prefixsuffix".equals(DisplayTextSanitizer.sanitize("prefix\u0000suffix")),
                "printable prefix/suffix was lost while dropping a control byte");
        check("Монгол ✓".equals(DisplayTextSanitizer.sanitize("Монгол ✓")),
                "valid Unicode text was changed");

        char[] longLine = new char[DisplayTextSanitizer.MAX_LINE_CHARS + 128];
        java.util.Arrays.fill(longLine, 'x');
        String bounded = DisplayTextSanitizer.sanitize(new String(longLine));
        check(bounded.length() == DisplayTextSanitizer.MAX_LINE_CHARS,
                "incoming display row did not respect the 65,536-character cap");
        check(bounded.endsWith("...[truncated]"), "bounded row did not show its truncation marker");

        char[] unicodeLine = new char[DisplayTextSanitizer.MAX_LINE_CHARS + 8];
        java.util.Arrays.fill(unicodeLine, 'x');
        unicodeLine[DisplayTextSanitizer.MAX_LINE_CHARS - 1] = '\uD83D';
        unicodeLine[DisplayTextSanitizer.MAX_LINE_CHARS] = '\uDE00';
        String unicodeBounded = DisplayTextSanitizer.sanitize(new String(unicodeLine));
        check(!Character.isHighSurrogate(unicodeBounded.charAt(unicodeBounded.indexOf(" ...[truncated]") - 1)),
                "truncation split a UTF-16 surrogate pair");

        System.out.println("PASS: printable fast path, ANSI/control cleanup, tabs, Unicode and bounded log rows");
    }
}