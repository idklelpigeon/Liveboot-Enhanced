package eu.chainfire.liveboot.shell;

import java.util.Arrays;
import java.util.List;

public final class ParserSmokeTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        List<ScriptParser.ScriptLine> script = ScriptParser.parse(Arrays.asList(
                "[wait=125]",
                "[pause=75]",
                "Online",
                "[replace]",
                "",
                "[color=green]",
                "Ready",
                "[replace \"ERROR\" with \"OK\"]",
                "[progress=130]",
                "[image=wallpaper.webp,front,fadein=875,fadeout=1250]",
                "[clear]",
                "[fill]"
        ));

        check(script.size() == 7, "unexpected parsed action count: " + script.size());
        check("Online".equals(script.get(0).text), "normal text was not parsed");
        check(script.get(0).wait == 125L && script.get(0).pause == 75L, "wait/pause timing failed");
        check(script.get(0).spans.size() == 1 && script.get(0).spans.get(0).text == script.get(0).text,
                "ordinary text did not take the allocation-light single-span path");
        check("Ready".equals(script.get(1).text), "replace-next text missing");
        check(script.get(1).replacePrevious, "bare [replace] did not mark the next line");
        check(script.get(1).spans.get(0).color == 0xFF00FF00, "line color did not persist");
        check(script.get(2).isReplace, "parameterized replace was not parsed");
        check("ERROR".equals(script.get(2).oldText) && "OK".equals(script.get(2).newText), "replace arguments wrong");
        check(script.get(3).isProgress && script.get(3).progressValue == 100, "progress clamp failed");
        check(script.get(4).isImage && "wallpaper.webp".equals(script.get(4).imageName)
                && script.get(4).imageLayer == 1, "image front-layer directive failed");
        check(script.get(4).imageFadeInMs == 875 && script.get(4).imageFadeOutMs == 1250,
                "per-image fade durations were not parsed");
        check(script.get(5).isClear, "clear directive failed");
        check(script.get(6).isFill, "fill directive failed");

        List<ScriptParser.ScriptLine> imageOptions = ScriptParser.parse(Arrays.asList(
                "[image=logo.png,fadeout=999999,fadein=0,behind]",
                "[image=instant.png,fadein=-5,fadeout=oops]",
                "[image=legacy.png,front]"
        ));
        check(imageOptions.get(0).imageLayer == 0 && imageOptions.get(0).imageFadeInMs == 0
                        && imageOptions.get(0).imageFadeOutMs == ScriptParser.MAX_IMAGE_FADE_MS,
                "image options order, zero duration, or ten-second clamp failed");
        check(imageOptions.get(1).imageFadeInMs == -1 && imageOptions.get(1).imageFadeOutMs == -1,
                "invalid/negative image fade values should fall back to settings.conf");
        check(imageOptions.get(2).imageFadeInMs == -1 && imageOptions.get(2).imageFadeOutMs == -1,
                "legacy image syntax should preserve config defaults");

        List<ScriptParser.ScriptLine> colored = ScriptParser.parse(Arrays.asList(
                "Plain [w=red]ERROR[/w]",
                "[highlight \"FAILED\" yellow]",
                "Service FAILED"
        ));
        check("Plain ERROR".equals(colored.get(0).text), "inline color tags leaked into text");
        check(colored.get(0).spans.size() == 2, "inline color spans were not separated");
        check(colored.get(0).spans.get(1).color == 0xFFFF0000, "inline word color was incorrect");
        check(colored.get(1).spans.get(1).color == 0xFFFFFF00, "highlight rule did not color its word");

        List<TextSpan> replaced = TextSpan.replace(colored.get(1).spans, "FAILED", "OK");
        check(replaced != null && "Service OK".equals(TextSpan.plain(replaced)), "literal span replacement failed");
        check(replaced.get(1).color == 0xFFFFFF00, "replacement did not preserve the original matched color");

        StringBuilder maximumReplacement = new StringBuilder();
        for (int i = 0; i < 65_536; i++) maximumReplacement.append('x');
        List<TextSpan> exactLimitReplacement = TextSpan.replace(
                TextSpan.single("a", 0xFFFFFFFF), "a", maximumReplacement.toString());
        check(exactLimitReplacement != null && TextSpan.plain(exactLimitReplacement).length() == 65_536,
                "replacement at the per-line character limit was rejected");
        check(TextSpan.replace(TextSpan.single("aa", 0xFFFFFFFF), "a", maximumReplacement.toString()) == null,
                "replacement expansion beyond the per-line limit was not rejected");

        StringBuilder alternatingText = new StringBuilder(65_536);
        int[] alternatingColors = new int[65_536];
        for (int i = 0; i < alternatingColors.length; i++) {
            alternatingText.append((char) ('a' + (i % 26)));
            alternatingColors[i] = (i & 1) == 0 ? 0xFFFFFFFF : 0xFF00FF00;
        }
        List<TextSpan> boundedSpans = TextSpan.fromChars(alternatingText, alternatingColors, 0, alternatingColors.length);
        check(boundedSpans.size() <= TextSpan.MAX_SPANS_PER_LINE,
                "pathological alternating colors exceeded the per-line span budget");
        check(alternatingText.toString().equals(TextSpan.plain(boundedSpans)),
                "span coalescing discarded or reordered text");

        ScriptParser.Session lineBackground = new ScriptParser.Session(false);
        check(lineBackground.parseLine("[linebg=on,2]") == null, "temporary line background directive leaked as text");
        ScriptParser.ScriptLine bg1 = lineBackground.parseLine("first highlighted row");
        ScriptParser.ScriptLine bg2 = lineBackground.parseLine("second highlighted row");
        ScriptParser.ScriptLine bg3 = lineBackground.parseLine("normal row again");
        check(bg1.lineBackground && bg2.lineBackground && !bg3.lineBackground,
                "counted line background did not apply to exactly two visible lines");
        check(lineBackground.parseLine("[linebg=on]") == null, "persistent line background directive leaked");
        check(lineBackground.parseLine("persistent on").lineBackground,
                "persistent line background on did not stay enabled");
        check(lineBackground.parseLine("[linebg=off,1]") == null, "temporary background-off directive leaked");
        check(!lineBackground.parseLine("one line without background").lineBackground,
                "temporary line background off did not affect one line");
        check(lineBackground.parseLine("background restored").lineBackground,
                "temporary line background override did not restore persistent state");
        check(lineBackground.parseLine("[linebg=default]") == null, "line background default directive leaked");
        check(!lineBackground.parseLine("back to configured default").lineBackground,
                "line background default did not restore settings.conf default");

        ScriptParser.Session defaultOn = new ScriptParser.Session(true);
        check(defaultOn.parseLine("inherits configured global background").lineBackground,
                "parser session did not inherit line_background setting");
        check(defaultOn.parseLine("[linebg=off,count=2]") == null,
                "count= alias was not accepted for line background");
        check(!defaultOn.parseLine("override row one").lineBackground
                        && !defaultOn.parseLine("override row two").lineBackground
                        && defaultOn.parseLine("configured background restored").lineBackground,
                "counted line background off did not restore global default");

        ScriptParser.Session liveboot = new ScriptParser.Session(false);
        ScriptParser.ScriptLine liveNative = liveboot.parseLine("[liveboot]");
        ScriptParser.ScriptLine liveGreen = liveboot.parseLine("[liveboot=green]");
        ScriptParser.ScriptLine liveWhite = liveboot.parseLine("[liveboot,color=white]");
        ScriptParser.ScriptLine liveRainbow = liveboot.parseLine("[liveboot=rainbow]");
        ScriptParser.ScriptLine liveOff = liveboot.parseLine("[liveboot=off]");
        check(liveNative.isLiveboot && liveNative.livebootMode == ScriptParser.LIVEBOOT_ORIGINAL,
                "plain [liveboot] did not select native LiveBoot colors");
        check(liveGreen.isLiveboot && liveGreen.livebootMode == ScriptParser.LIVEBOOT_GREEN,
                "green LiveBoot mode was not parsed");
        check(liveWhite.isLiveboot && liveWhite.livebootMode == ScriptParser.LIVEBOOT_WHITE,
                "color=white LiveBoot mode was not parsed");
        check(liveRainbow.isLiveboot && liveRainbow.livebootMode == ScriptParser.LIVEBOOT_RAINBOW,
                "rainbow LiveBoot mode was not parsed");
        check(liveOff.isLiveboot && liveOff.livebootMode == ScriptParser.LIVEBOOT_OFF,
                "LiveBoot off mode was not parsed");
        ScriptParser.ScriptLine invalidLiveboot = liveboot.parseLine("[liveboot=infrared]");
        check(!invalidLiveboot.isLiveboot && "[liveboot=infrared]".equals(invalidLiveboot.text),
                "unknown LiveBoot mode should remain visible rather than silently changing behavior");

        ScriptParser.Session livebootBackground = new ScriptParser.Session(false);
        livebootBackground.parseLine("[linebg=on,2]");
        ScriptParser.ScriptLine livebootWithTemporaryBg = livebootBackground.parseLine("[liveboot]");
        check(!livebootWithTemporaryBg.lineBackground,
                "temporary counted line background must not become permanent live-log background");
        check(livebootBackground.parseLine("first scripted row").lineBackground
                        && livebootBackground.parseLine("second scripted row").lineBackground
                        && !livebootBackground.parseLine("third scripted row").lineBackground,
                "liveboot switch incorrectly consumed counted script-row background override");

        System.out.println("PASS: parser timing, replace, progress, image fades, inline colors, highlights, bounded replacement, liveboot modes, and counted line backgrounds");
    }
}
