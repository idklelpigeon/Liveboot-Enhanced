package eu.chainfire.liveboot.shell;

/**
 * Normalizes incoming terminal/log lines before they are measured and drawn by Android Canvas.
 * Log messages are not guaranteed to be plain printable text: some producers include ANSI
 * escapes, tabs, carriage returns, or other control bytes. Those sequences can produce odd
 * glyphs, misleading widths, and rows that appear to run across the whole display.
 */
final class DisplayTextSanitizer {
    static final int MAX_LINE_CHARS = 65_536;
    private static final String TRUNCATED_SUFFIX = " ...[truncated]";

    private DisplayTextSanitizer() { }

    static String sanitize(String source) {
        if (source == null || source.length() == 0) return "";

        StringBuilder output = null;
        int column = 0;
        boolean truncated = false;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);

            if (c == '\u001B') { // ESC: discard a complete CSI/string sequence or the lone control.
                if (output == null) output = beginOutput(source, i);
                if (i + 1 < source.length() && source.charAt(i + 1) == '[') {
                    i += 2;
                    while (i < source.length()) {
                        char end = source.charAt(i);
                        if (end >= '@' && end <= '~') break;
                        i++;
                    }
                } else if (i + 1 < source.length()
                        && isEscapeStringIntroducer(source.charAt(i + 1))) {
                    char introducer = source.charAt(i + 1);
                    boolean osc = introducer == ']';
                    i += 2;
                    while (i < source.length()) {
                        char end = source.charAt(i);
                        if ((osc && end == '\u0007') || end == '\u009C') break;
                        if (end == '\u001B' && i + 1 < source.length()
                                && source.charAt(i + 1) == '\\') {
                            i++;
                            break;
                        }
                        i++;
                    }
                } else if (i + 1 < source.length()) {
                    // Other ECMA-48 ESC sequences may contain intermediate bytes before
                    // their final byte (for example ESC ( B). Consume the complete sequence.
                    int end = i + 1;
                    while (end < source.length()) {
                        char candidate = source.charAt(end);
                        if (candidate < 0x20 || candidate > 0x2F) break;
                        end++;
                    }
                    if (end < source.length() && source.charAt(end) >= 0x30
                            && source.charAt(end) <= 0x7E) {
                        i = end;
                    } else {
                        i++;
                    }
                }
                continue;
            }

            // Eight-bit C1 forms: CSI, OSC, DCS, SOS, PM and APC. Treat their string
            // payloads as terminal control data rather than displaying escape parameters.
            if (c == '\u009B') {
                if (output == null) output = beginOutput(source, i);
                while (++i < source.length()) {
                    char end = source.charAt(i);
                    if (end >= '@' && end <= '~') break;
                }
                continue;
            }
            if (isC1StringIntroducer(c)) {
                if (output == null) output = beginOutput(source, i);
                boolean osc = c == '\u009D';
                while (++i < source.length()) {
                    char end = source.charAt(i);
                    if ((osc && end == '\u0007') || end == '\u009C') break;
                    if (end == '\u001B' && i + 1 < source.length()
                            && source.charAt(i + 1) == '\\') {
                        i++;
                        break;
                    }
                }
                continue;
            }

            if (c == '\t') {
                int spaces = 4 - (column & 3); // deterministic four-column tab stops
                if (output == null) output = beginOutput(source, i);
                if (output.length() + spaces > MAX_LINE_CHARS) {
                    truncated = true;
                    break;
                }
                for (int j = 0; j < spaces; j++) output.append(' ');
                column += spaces;
                continue;
            }

            // Drop terminal control bytes. CR/LF become a separator so adjacent words do not
            // collapse together if a producer embeds a line break inside its message payload.
            if (c == '\r' || c == '\n') {
                if (output == null) output = beginOutput(source, i);
                if (output.length() >= MAX_LINE_CHARS) {
                    truncated = true;
                    break;
                }
                output.append(' ');
                column++;
                continue;
            }
            if (c == '\b' || c == '\u0000' || c == '\u007F'
                    || c < 0x20 || (c >= 0x80 && c <= 0x9F)) {
                if (output == null) output = beginOutput(source, i);
                continue;
            }

            if (output == null) {
                // Keep the zero-allocation fast path for ordinary printable log lines.
                if (i < MAX_LINE_CHARS) {
                    column++;
                    continue;
                }
                int prefixEnd = safePrefixEnd(source, MAX_LINE_CHARS);
                output = new StringBuilder(source.substring(0, prefixEnd));
                truncated = true;
                break;
            }
            if (output.length() >= MAX_LINE_CHARS) {
                truncated = true;
                break;
            }
            output.append(c);
            column++;
        }

        if (output == null) return source.length() <= MAX_LINE_CHARS
                ? source : source.substring(0, MAX_LINE_CHARS) + TRUNCATED_SUFFIX;
        if (truncated) {
            int suffixLength = TRUNCATED_SUFFIX.length();
            if (output.length() > MAX_LINE_CHARS - suffixLength) {
                int keep = MAX_LINE_CHARS - suffixLength;
                if (keep > 0 && keep < output.length()
                        && Character.isHighSurrogate(output.charAt(keep - 1))
                        && Character.isLowSurrogate(output.charAt(keep))) {
                    keep--;
                }
                output.setLength(keep);
            }
            output.append(TRUNCATED_SUFFIX);
        }
        return output.toString();
    }

    private static StringBuilder beginOutput(String source, int prefixLength) {
        StringBuilder output = new StringBuilder(Math.min(source.length(), MAX_LINE_CHARS));
        if (prefixLength > 0) output.append(source, 0, prefixLength);
        return output;
    }

    private static boolean isEscapeStringIntroducer(char value) {
        return value == ']' || value == 'P' || value == 'X' || value == '^' || value == '_';
    }

    private static boolean isC1StringIntroducer(char value) {
        return value == '\u0090' || value == '\u0098' || value == '\u009D'
                || value == '\u009E' || value == '\u009F';
    }

    private static int safePrefixEnd(String source, int requestedEnd) {
        if (requestedEnd > 0 && requestedEnd < source.length()
                && Character.isHighSurrogate(source.charAt(requestedEnd - 1))
                && Character.isLowSurrogate(source.charAt(requestedEnd))) {
            return requestedEnd - 1;
        }
        return requestedEnd;
    }
}