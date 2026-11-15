package eu.chainfire.liveboot.shell;

import android.graphics.Color;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the small, line-oriented message language used by the LiveBoot module.
 *
 * <p>Color can be set for a whole line ({@code [color=...]} on its own line, persistent) and for
 * individual words inside a line ({@code [w=...]word[/w]}, or persistent {@code [highlight ...]}
 * rules that color every matching word in the lines that follow).
 */
public final class ScriptParser {
    private static final long MAX_DELAY_MS = 7L * 24L * 60L * 60L * 1000L;
    /** Image fades are deliberately bounded so a typo cannot keep a texture transition alive. */
    public static final int MAX_IMAGE_FADE_MS = 10_000;
    public static final int LIVEBOOT_NONE = -1;
    public static final int LIVEBOOT_ORIGINAL = 0;
    public static final int LIVEBOOT_GREEN = 1;
    public static final int LIVEBOOT_WHITE = 2;
    public static final int LIVEBOOT_RAINBOW = 3;
    public static final int LIVEBOOT_OFF = 4;
    public static final int MAX_LINE_BACKGROUND_COUNT = 10_000;
    private static final Pattern TIMING = Pattern.compile("^\\[(wait|delay|pause)=(-?\\d+)\\]$", Pattern.CASE_INSENSITIVE);
    private static final Pattern REPLACE = Pattern.compile("^\\[replace\\s+\"([^\"]*)\"\\s+with\\s+\"([^\"]*)\"\\]$", Pattern.CASE_INSENSITIVE);
    private static final Pattern REPLACE_PREVIOUS = Pattern.compile("^\\[replace\\]$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PROGRESS = Pattern.compile("^\\[progress(?:\\s+|=)(-?\\d+)\\]$", Pattern.CASE_INSENSITIVE);
    private static final Pattern IMAGE = Pattern.compile("^\\[image=(.*?)\\]$", Pattern.CASE_INSENSITIVE);
    private static final Pattern COLOR = Pattern.compile("^\\[color=([^\\]]*)\\]$", Pattern.CASE_INSENSITIVE);
    /** [liveboot], [liveboot=green], [liveboot,color=rainbow], or [liveboot=off]. */
    private static final Pattern LIVEBOOT = Pattern.compile(
            "^\\[liveboot(?:\\s*(?:=|,)\\s*(?:(?:color|mode)=)?(original|native|default|green|white|rainbow|off))?\\]$",
            Pattern.CASE_INSENSITIVE);
    /** Persistent [linebg=on/off/default], or a bounded temporary override [linebg=on,3]. */
    private static final Pattern LINE_BACKGROUND = Pattern.compile(
            "^\\[linebg=(on|off|default)(?:\\s*,\\s*(?:count=)?(\\d+))?\\]$",
            Pattern.CASE_INSENSITIVE);
    /** [highlight "word" color]  /  [highlight "word"=color]  /  [highlight "word" with color] */
    private static final Pattern HIGHLIGHT = Pattern.compile(
            "^\\[highlight\\s+\"([^\"]+)\"\\s*(?:=|with\\s+)?\\s*([^\\]\\s\"]+)\\]$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HIGHLIGHT_CLEAR = Pattern.compile(
            "^\\[highlight(?:=|\\s+)(?:clear|none|off)\\]$", Pattern.CASE_INSENSITIVE);
    /** Inline word color tags: [w=red] / [word=#FF8800] to open, [/w] / [/word] to close. */
    private static final Pattern INLINE_TAG = Pattern.compile(
            "\\[(?:(?:w|word)=([^\\]]*)|/(?:w|word))\\]", Pattern.CASE_INSENSITIVE);

    private static final int MAX_HIGHLIGHT_RULES = 64;

    public static final class ScriptLine {
        /** Plain text of the line (no color tags). */
        public final String text;
        /** The line as colored runs; never null. Empty for blank lines and non-text actions. */
        public final List<TextSpan> spans;
        public final long wait;
        public final long pause;
        /** The line color in effect (the base color of the spans). */
        public final int color;
        public final boolean isClear;
        public final boolean isFill;
        public final boolean isReplace;
        public final String oldText;
        public final String newText;
        public final boolean replacePrevious;
        public final boolean isProgress;
        public final int progressValue;
        public final boolean isImage;
        public final String imageName;
        /** -1 = use settings.conf, 0 = behind text, 1 = in front of text. */
        public final int imageLayer;
        /** -1 = use settings.conf; otherwise 0..MAX_IMAGE_FADE_MS. */
        public final int imageFadeInMs;
        /** -1 = use settings.conf; otherwise 0..MAX_IMAGE_FADE_MS. */
        public final int imageFadeOutMs;
        /** Per-logical-line background choice, including all wrapped display rows. */
        public final boolean lineBackground;
        /** True when this action switches the original LiveBoot live output on/off. */
        public final boolean isLiveboot;
        /** One of LIVEBOOT_*; LIVEBOOT_NONE for all other actions. */
        public final int livebootMode;

        private ScriptLine(List<TextSpan> spans, long wait, long pause, int color, boolean isClear,
                           boolean isFill, boolean isReplace, String oldText,
                           String newText, boolean replacePrevious, boolean isProgress, int progressValue,
                           boolean isImage, String imageName, int imageLayer,
                           int imageFadeInMs, int imageFadeOutMs,
                           boolean lineBackground, boolean isLiveboot, int livebootMode) {
            this.spans = spans == null ? new ArrayList<TextSpan>() : spans;
            this.text = this.spans.size() == 1 ? this.spans.get(0).text : TextSpan.plain(this.spans);
            this.wait = wait;
            this.pause = pause;
            this.color = color;
            this.isClear = isClear;
            this.isFill = isFill;
            this.isReplace = isReplace;
            this.oldText = oldText == null ? "" : oldText;
            this.newText = newText == null ? "" : newText;
            this.replacePrevious = replacePrevious;
            this.isProgress = isProgress;
            this.progressValue = progressValue;
            this.isImage = isImage;
            this.imageName = imageName == null ? "" : imageName;
            this.imageLayer = imageLayer;
            this.imageFadeInMs = imageFadeInMs;
            this.imageFadeOutMs = imageFadeOutMs;
            this.lineBackground = lineBackground;
            this.isLiveboot = isLiveboot;
            this.livebootMode = livebootMode;
        }
    }

    private static final class HighlightRule {
        final String word;
        final int color;
        HighlightRule(String word, int color) {
            this.word = word;
            this.color = color;
        }
    }

    private ScriptParser() { }

    /**
     * Stateful, one-line-at-a-time parser. A Session keeps only the small amount of directive
     * state (current color, pending timing, replace-next, and highlight rules), not the script.
     */
    public static final class Session {
        private long pendingWait = 0L;
        private long pendingPause = 0L;
        private int currentColor = Color.WHITE;
        private boolean replaceNextLine = false;
        private final List<HighlightRule> rules = new ArrayList<>();
        private final boolean defaultLineBackground;
        private boolean persistentLineBackground;
        private int temporaryLineBackgroundMode = -1; // -1 none, 0 off, 1 on
        private int temporaryLineBackgroundRemaining = 0;

        public Session() { this(false); }

        public Session(boolean defaultLineBackground) {
            this.defaultLineBackground = defaultLineBackground;
            this.persistentLineBackground = defaultLineBackground;
        }

        private boolean currentLineBackground() {
            if (temporaryLineBackgroundRemaining > 0) return temporaryLineBackgroundMode == 1;
            return persistentLineBackground;
        }

        /** Consume a temporary line-background override only for a visible text/progress line. */
        private boolean consumeLineBackgroundForVisibleLine() {
            boolean selected = currentLineBackground();
            if (temporaryLineBackgroundRemaining > 0) {
                temporaryLineBackgroundRemaining--;
                if (temporaryLineBackgroundRemaining == 0) temporaryLineBackgroundMode = -1;
            }
            return selected;
        }

        /**
         * Parse one source line. Returns null for directives that only change parser state; a
         * non-null result represents one action for the playback worker to execute.
         */
        public ScriptLine parseLine(String rawLine) {
            String line = rawLine == null ? "" : rawLine.trim();
            // Blank separators do not consume a pending replace-next-line directive.
            if (replaceNextLine && line.length() == 0) return null;

            // Most boot-log rows are ordinary text and do not begin with a directive marker.
            // Skip every directive regex for those rows; parseSpans has its own no-tag fast path.
            if (line.length() == 0 || line.charAt(0) != '[') {
                ScriptLine result = make(parseSpans(line, currentColor, rules), pendingWait, pendingPause,
                        currentColor, false, false, false, "", "", replaceNextLine, false, 0,
                    consumeLineBackgroundForVisibleLine());
                pendingWait = pendingPause = 0L;
                replaceNextLine = false;
                return result;
            }

            Matcher timing = TIMING.matcher(line);
            if (timing.matches()) {
                long duration = parseDuration(timing.group(2));
                String kind = timing.group(1).toLowerCase(Locale.ROOT);
                if ("pause".equals(kind)) pendingPause = duration;
                else pendingWait = duration; // [delay=] is an alias for [wait=]
                return null;
            }

            Matcher lineBackground = LINE_BACKGROUND.matcher(line);
            if (lineBackground.matches()) {
                String requested = lineBackground.group(1).toLowerCase(Locale.ROOT);
                String countText = lineBackground.group(2);
                if (countText == null) {
                    temporaryLineBackgroundMode = -1;
                    temporaryLineBackgroundRemaining = 0;
                    if ("default".equals(requested)) {
                        persistentLineBackground = defaultLineBackground;
                    } else {
                        persistentLineBackground = "on".equals(requested);
                    }
                    return null;
                }
                try {
                    int count = Integer.parseInt(countText);
                    if (count >= 1 && count <= MAX_LINE_BACKGROUND_COUNT) {
                        temporaryLineBackgroundMode = "on".equals(requested) ? 1
                                : ("off".equals(requested) ? 0 : (defaultLineBackground ? 1 : 0));
                        temporaryLineBackgroundRemaining = count;
                        return null;
                    }
                } catch (NumberFormatException ignored) {
                    // Invalid count: fall through and display the directive literally.
                }
            }

            Matcher liveboot = LIVEBOOT.matcher(line);
            if (liveboot.matches()) {
                String requested = liveboot.group(1);
                int mode = parseLivebootMode(requested);
                ScriptLine result = new ScriptLine(null, pendingWait, pendingPause, currentColor,
                        false, false, false, "", "", false, false, 0,
                        false, "", -1, -1, -1, persistentLineBackground, true, mode);
                pendingWait = pendingPause = 0L;
                return result;
            }

            Matcher image = IMAGE.matcher(line);
            if (image.matches()) {
                String[] imageParts = image.group(1).split(",", -1);
                String imageSpec = imageParts.length == 0 ? "" : imageParts[0].trim();
                int imageLayer = -1;
                int imageFadeInMs = -1;
                int imageFadeOutMs = -1;
                for (int i = 1; i < imageParts.length; i++) {
                    String option = imageParts[i].trim();
                    if ("front".equalsIgnoreCase(option)) {
                        imageLayer = 1;
                    } else if ("behind".equalsIgnoreCase(option)) {
                        imageLayer = 0;
                    } else if (option.regionMatches(true, 0, "fadein=", 0, 7)) {
                        imageFadeInMs = parseImageFade(option.substring(7), imageFadeInMs);
                    } else if (option.regionMatches(true, 0, "fadeout=", 0, 8)) {
                        imageFadeOutMs = parseImageFade(option.substring(8), imageFadeOutMs);
                    }
                }
                ScriptLine result = new ScriptLine(null, pendingWait, pendingPause, currentColor, false, false,
                        false, "", "", false, false, 0, true, imageSpec, imageLayer,
                        imageFadeInMs, imageFadeOutMs, currentLineBackground(), false, LIVEBOOT_NONE);
                pendingWait = pendingPause = 0L;
                return result;
            }

            // Whole-line color: persists until the next [color=...]. Unchanged behavior.
            Matcher color = COLOR.matcher(line);
            if (color.matches()) {
                int parsed = parseColor(color.group(1));
                if (parsed != Integer.MIN_VALUE) currentColor = parsed;
                return null;
            }

            if (HIGHLIGHT_CLEAR.matcher(line).matches()) {
                rules.clear();
                return null;
            }
            Matcher highlight = HIGHLIGHT.matcher(line);
            if (highlight.matches()) {
                String word = highlight.group(1);
                String colorText = highlight.group(2);
                // Drop any earlier rule for the same word; "none"/"off"/"clear" only removes it.
                for (int i = rules.size() - 1; i >= 0; i--) {
                    if (rules.get(i).word.equals(word)) rules.remove(i);
                }
                String lower = colorText.toLowerCase(Locale.ROOT);
                if (!("none".equals(lower) || "off".equals(lower) || "clear".equals(lower))) {
                    int parsed = parseColor(colorText);
                    if (parsed != Integer.MIN_VALUE && rules.size() < MAX_HIGHLIGHT_RULES) {
                        rules.add(new HighlightRule(word, parsed));
                    }
                }
                return null;
            }

            if ("[clear]".equalsIgnoreCase(line)) {
                ScriptLine result = make(null, pendingWait, pendingPause, currentColor, true, false,
                        false, "", "", false, false, 0);
                pendingWait = pendingPause = 0L;
                replaceNextLine = false;
                return result;
            }

            if ("[fill]".equalsIgnoreCase(line)) {
                ScriptLine result = make(null, pendingWait, pendingPause, currentColor, false, true,
                        false, "", "", false, false, 0);
                pendingWait = pendingPause = 0L;
                replaceNextLine = false;
                return result;
            }

            if (REPLACE_PREVIOUS.matcher(line).matches()) {
                // The next visible text/progress line replaces the latest displayed script line.
                replaceNextLine = true;
                return null;
            }

            Matcher replace = REPLACE.matcher(line);
            if (replace.matches()) {
                ScriptLine result = make(null, pendingWait, pendingPause, currentColor, false, false,
                        true, replace.group(1), replace.group(2), false, false, 0);
                pendingWait = pendingPause = 0L;
                replaceNextLine = false;
                return result;
            }

            Matcher progress = PROGRESS.matcher(line);
            if (progress.matches()) {
                int value;
                try {
                    value = Integer.parseInt(progress.group(1));
                } catch (NumberFormatException ignored) {
                    value = 0;
                }
                value = Math.max(0, Math.min(100, value));
                ScriptLine result = make(null, pendingWait, pendingPause, currentColor, false, false,
                        false, "", "", replaceNextLine, true, value, consumeLineBackgroundForVisibleLine());
                pendingWait = pendingPause = 0L;
                replaceNextLine = false;
                return result;
            }

            ScriptLine result = make(parseSpans(line, currentColor, rules), pendingWait, pendingPause,
                    currentColor, false, false, false, "", "", replaceNextLine, false, 0,
                    consumeLineBackgroundForVisibleLine());
            pendingWait = pendingPause = 0L;
            replaceNextLine = false;
            return result;
        }
    }

    /**
     * Backwards-compatible convenience API for callers that already have lines in memory.
     * The runtime uses Session directly so large message files are never materialized as a list.
     */
    public static List<ScriptLine> parse(List<String> lines) {
        List<ScriptLine> output = new ArrayList<>();
        if (lines == null) return output;
        Session session = new Session();
        for (String line : lines) {
            ScriptLine parsed = session.parseLine(line);
            if (parsed != null) output.add(parsed);
        }
        return output;
    }

    /**
     * Turn a text line into colored runs. Inline {@code [w=COLOR]..[/w]} tags take priority; the
     * persistent highlight rules then color matching words that were not colored explicitly.
     */
    static List<TextSpan> parseSpans(String line, int baseColor, List<HighlightRule> rules) {
        if (line == null || line.length() == 0) return new ArrayList<>();

        boolean hasInlineTags = false;
        if (line.indexOf('[') >= 0) {
            Matcher quickCheck = INLINE_TAG.matcher(line);
            hasInlineTags = quickCheck.find();
        }
        boolean hasHighlights = rules != null && !rules.isEmpty();

        // The overwhelmingly common case is plain, unhighlighted text. Keep its original String
        // as one span; do not allocate a boxed color and Boolean object for every character.
        if (!hasInlineTags && !hasHighlights) return TextSpan.single(line, baseColor);

        final String plain;
        final int[] colors;
        final boolean[] explicit;
        if (!hasInlineTags) {
            plain = line;
            colors = new int[line.length()];
            Arrays.fill(colors, baseColor);
            explicit = new boolean[line.length()];
        } else {
            StringBuilder text = new StringBuilder(line.length());
            colors = new int[line.length()];
            explicit = new boolean[line.length()];
            List<Integer> stack = new ArrayList<>();
            Matcher tag = INLINE_TAG.matcher(line);
            int last = 0;
            int used = 0;
            while (tag.find()) {
                used = appendRun(line, last, tag.start(), baseColor, stack, text, colors, explicit, used);
                String openValue = tag.group(1);
                if (openValue != null) {
                    int parsed = parseColor(openValue);
                    if (parsed != Integer.MIN_VALUE) {
                        stack.add(parsed);
                    } else { // unknown color: keep the tag visible so the mistake is easy to spot
                        used = appendRun(line, tag.start(), tag.end(), baseColor, stack,
                                text, colors, explicit, used);
                    }
                } else if (!stack.isEmpty()) {
                    stack.remove(stack.size() - 1);
                } else {
                    used = appendRun(line, tag.start(), tag.end(), baseColor, stack,
                            text, colors, explicit, used);
                }
                last = tag.end();
            }
            used = appendRun(line, last, line.length(), baseColor, stack, text, colors, explicit, used);
            plain = text.toString();
        }

        if (hasHighlights && plain.length() > 0) {
            for (HighlightRule rule : rules) applyRule(plain, rule, colors, explicit);
        }
        return TextSpan.fromChars(plain, colors, 0, plain.length());
    }

    /** Append one visible run and fill primitive per-character metadata without boxing. */
    private static int appendRun(String source, int from, int to, int baseColor, List<Integer> stack,
                                 StringBuilder text, int[] colors, boolean[] explicit, int used) {
        if (to <= from) return used;
        boolean isExplicit = !stack.isEmpty();
        int color = isExplicit ? stack.get(stack.size() - 1) : baseColor;
        text.append(source, from, to);
        Arrays.fill(colors, used, used + (to - from), color);
        if (isExplicit) Arrays.fill(explicit, used, used + (to - from), true);
        return used + (to - from);
    }

    /** Color every occurrence of the rule's word; whole-word where the word's edges are letters/digits. */
    private static void applyRule(String plain, HighlightRule rule, int[] colors, boolean[] explicit) {
        String word = rule.word;
        if (word.length() == 0) return;
        boolean needStartBoundary = Character.isLetterOrDigit(word.charAt(0));
        boolean needEndBoundary = Character.isLetterOrDigit(word.charAt(word.length() - 1));
        int from = 0;
        while (from <= plain.length() - word.length()) {
            int at = plain.indexOf(word, from);
            if (at < 0) break;
            int end = at + word.length();
            boolean startOk = !needStartBoundary || at == 0 || !Character.isLetterOrDigit(plain.charAt(at - 1));
            boolean endOk = !needEndBoundary || end == plain.length() || !Character.isLetterOrDigit(plain.charAt(end));
            if (startOk && endOk) {
                for (int i = at; i < end; i++) {
                    if (!explicit[i]) colors[i] = rule.color;
                }
                from = end;
            } else {
                from = at + 1;
            }
        }
    }

    private static ScriptLine make(List<TextSpan> spans, long wait, long pause, int color,
                                   boolean clear, boolean fill, boolean replace,
                                   String oldText, String newText, boolean replacePrevious,
                                   boolean progress, int progressValue) {
        return make(spans, wait, pause, color, clear, fill, replace, oldText, newText,
                replacePrevious, progress, progressValue, false);
    }

    private static ScriptLine make(List<TextSpan> spans, long wait, long pause, int color,
                                   boolean clear, boolean fill, boolean replace,
                                   String oldText, String newText, boolean replacePrevious,
                                   boolean progress, int progressValue, boolean lineBackground) {
        return new ScriptLine(spans, wait, pause, color, clear, fill,
                replace, oldText, newText, replacePrevious, progress, progressValue,
                false, "", -1, -1, -1, lineBackground, false, LIVEBOOT_NONE);
    }

    private static int parseLivebootMode(String value) {
        if (value == null || value.length() == 0) return LIVEBOOT_ORIGINAL;
        String mode = value.toLowerCase(Locale.ROOT);
        if (mode.startsWith("color=")) mode = mode.substring(6);
        else if (mode.startsWith("mode=")) mode = mode.substring(5);
        if ("green".equals(mode)) return LIVEBOOT_GREEN;
        if ("white".equals(mode)) return LIVEBOOT_WHITE;
        if ("rainbow".equals(mode)) return LIVEBOOT_RAINBOW;
        if ("off".equals(mode)) return LIVEBOOT_OFF;
        if ("native".equals(mode) || "default".equals(mode) || "original".equals(mode)) {
            return LIVEBOOT_ORIGINAL;
        }
        return LIVEBOOT_ORIGINAL;
    }

    private static int parseImageFade(String value, int fallback) {
        try {
            long parsed = Long.parseLong(value.trim());
            if (parsed < 0L) return fallback;
            return (int) Math.min((long) MAX_IMAGE_FADE_MS, parsed);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static long parseDuration(String value) {
        try {
            return Math.max(0L, Math.min(MAX_DELAY_MS, Long.parseLong(value)));
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private static int parseColor(String value) {
        String color = value == null ? "" : value.trim();
        if (color.length() == 0) return Integer.MIN_VALUE;
        try {
            return Color.parseColor(color);
        } catch (IllegalArgumentException ignored) {
            return Integer.MIN_VALUE;
        }
    }
}
