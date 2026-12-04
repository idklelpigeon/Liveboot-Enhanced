#!/bin/sh
set -eu
ROOT="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT HUP INT TERM
RUNNER="$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/Runner.java"
READER="$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/MessageScriptReader.java"
PARSER="$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/ScriptParser.java"
TEXT_SPAN="$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/TextSpan.java"
POST_FS="$ROOT/liveboot_custom/post-fs-data.sh"
GUIDE="$ROOT/MESSAGE_GUIDE.md"
CHANGELOG="$ROOT/CHANGELOG.md"
SETTINGS="$ROOT/liveboot_custom/config/settings.conf"
IMAGE_GUIDE="$ROOT/liveboot_custom/images/README.md"

# Keep independent byte, source-line, and per-line bounds explicit.
grep -Fqx '    static final long MAX_FILE_BYTES = 100L * 1024L * 1024L;' "$READER" || {
    echo "FAIL: runtime message file cap is not 100 MiB" >&2; exit 1;
}
grep -Fqx '    static final int MAX_FILE_LINES = 1_000_000;' "$READER" || {
    echo "FAIL: runtime message line cap is not 1,000,000" >&2; exit 1;
}
grep -Fqx '    static final int MAX_LINE_CHARS = 65_536;' "$READER" || {
    echo "FAIL: per-line memory-safety cap is missing" >&2; exit 1;
}
grep -Fq 'new MessageScriptReader(mMessageFile)' "$RUNNER" || {
    echo "FAIL: runtime is not using the bounded streaming reader" >&2; exit 1;
}
grep -Fq 'ScriptParser.Session parser = new ScriptParser.Session(mLineBackground);' "$RUNNER" || {
    echo "FAIL: runtime is not using the stateful streaming parser" >&2; exit 1;
}
grep -Fqx '    private static final int MAX_DISPLAY_HISTORY_CHARS = 1_048_576;' "$RUNNER" || {
    echo "FAIL: replaceable display history has no aggregate character budget" >&2; exit 1;
}
grep -Fqx '    private static final int MAX_DISPLAY_HISTORY_SPANS = 65_536;' "$RUNNER" || {
    echo "FAIL: replaceable display history has no styled-span budget" >&2; exit 1;
}
grep -Fqx '    public static final int MAX_SPANS_PER_LINE = 4096;' "$TEXT_SPAN" || {
    echo "FAIL: pathological styled lines have no per-line span ceiling" >&2; exit 1;
}
grep -Fq 'ArrayDeque<DisplayLine> mDisplayedLines' "$RUNNER" || {
    echo "FAIL: display history is not using constant-time deque eviction" >&2; exit 1;
}
grep -Fq 'mDisplayedLines.removeFirst()' "$RUNNER" || {
    echo "FAIL: display history front eviction is not constant-time" >&2; exit 1;
}
grep -Fq 'applyScriptBatch(actions)' "$RUNNER" || {
    echo "FAIL: runtime is not batching consecutive script actions" >&2; exit 1;
}
grep -Fq 'message_timeout_ms' "$RUNNER" || {
    echo "FAIL: bounded message playback deadline is missing" >&2; exit 1;
}
grep -Fq 'ScriptControlBudget controlBudget' "$RUNNER" || {
    echo "FAIL: per-playback control-action quotas are not connected to the runtime" >&2; exit 1;
}
grep -Fq 'HANDLER_ACTION_TIMEOUT_MS = 5_000L' "$RUNNER" || {
    echo "FAIL: render-handler wait does not have a hard timeout" >&2; exit 1;
}
grep -Fq "line.charAt(0) !=" "$PARSER" || {
    echo "FAIL: ordinary text does not bypass directive regex parsing" >&2; exit 1;
}
grep -Fq 'static final int MAX_LINES = 64;' "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/ScriptActionBatch.java" || {
    echo "FAIL: script batch line bound is missing" >&2; exit 1;
}
grep -Fq 'addAll(List<List<TextSpan>> batch' "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/SpanTextManager.java" || {
    echo "FAIL: renderer batch append is missing" >&2; exit 1;
}
grep -Fq 'mPaint.breakText(plain, 0, n, true' "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/SpanTextManager.java" || {
    echo "FAIL: single-color renderer fast path is missing" >&2; exit 1;
}
grep -Fqx '    private static final int MAX_REPLACEMENT_LINE_CHARS = 65_536;' "$TEXT_SPAN" || {
    echo "FAIL: literal replacement has no output-length bound" >&2; exit 1;
}
if grep -Fq 'List<String> rawLines' "$RUNNER"; then
    echo "FAIL: runtime still retains a full raw-line list" >&2; exit 1
fi
if grep -Fq 'done < "$message_file"' "$POST_FS" || grep -Fq 'prewarm "$message_file"' "$POST_FS"; then
    echo "FAIL: early-boot cache warmer still scans or rereads the entire message file" >&2; exit 1
fi
grep -Fq '100 MiB (104,857,600 bytes)' "$GUIDE" || {
    echo "FAIL: message guide does not document the 100 MiB cap" >&2; exit 1;
}
grep -Fq '1,000,000 source lines' "$GUIDE" || {
    echo "FAIL: message guide does not document the source-line cap" >&2; exit 1;
}
grep -Fq '65,536 characters' "$GUIDE" || {
    echo "FAIL: message guide does not document the individual line cap" >&2; exit 1;
}
grep -Fq 'Stream message files one line at a time' "$CHANGELOG" || {
    echo "FAIL: changelog does not describe streaming playback" >&2; exit 1;
}

# Image fades must remain in the image renderer only and expose bounded millisecond controls.
grep -Fq 'ImageFade.fadeIn' "$RUNNER" || {
    echo "FAIL: image fade-in easing is not connected to the renderer" >&2; exit 1;
}
grep -Fq 'ImageFade.fadeOut' "$RUNNER" || {
    echo "FAIL: image fade-out easing is not connected to the renderer" >&2; exit 1;
}
grep -Fq 'mOutgoingImageTextureId' "$RUNNER" || {
    echo "FAIL: outgoing image texture transition path is missing" >&2; exit 1;
}
grep -Fq 'fadein=' "$GUIDE" && grep -Fq 'fadeout=' "$GUIDE" || {
    echo "FAIL: per-image fade syntax is not documented" >&2; exit 1;
}
grep -Fqx 'image_fade_in_ms=600' "$SETTINGS" || {
    echo "FAIL: default image fade-in duration is missing" >&2; exit 1;
}
grep -Fqx 'image_fade_out_ms=600' "$SETTINGS" || {
    echo "FAIL: default image fade-out duration is missing" >&2; exit 1;
}
grep -Fq 'fadein=milliseconds' "$IMAGE_GUIDE" || {
    echo "FAIL: image directory guide does not document animation overrides" >&2; exit 1;
}
grep -Fq 'LIVEBOOT_RAINBOW' "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/ScriptParser.java" || {
    echo "FAIL: scripted LiveBoot output modes are missing" >&2; exit 1;
}
# Verify that the new direction setting is wired through configuration, renderer setup,
# and the LiveBoot toggle path, and that [fill] retains its append-blank-rows semantics.
grep -Fq '"scroll_direction".equals(key)' "$RUNNER" || {
    echo "FAIL: scroll_direction is not parsed from module settings" >&2; exit 1;
}
grep -Fq 'setScrollFromTop(mScrollFromTop)' "$RUNNER" || {
    echo "FAIL: configured scroll direction is not applied to the renderer" >&2; exit 1;
}
grep -Fq 'mLivebootGeneration.get() != livebootGeneration' "$RUNNER" || {
    echo "FAIL: queued log output is not invalidated across LiveBoot mode switches" >&2; exit 1;
}
grep -Fq 'mTextManager.fill()' "$RUNNER" || {
    echo "FAIL: [fill] no longer appends blank rows to the visible display" >&2; exit 1;
}
grep -Fqx 'scroll_direction=bottom' "$SETTINGS" || {
    echo "FAIL: the default scroll direction does not preserve original bottom-up behavior" >&2; exit 1;
}
grep -Fq 'scroll_direction=top' "$GUIDE" || {
    echo "FAIL: top-down scrolling is not documented" >&2; exit 1;
}
grep -Fq 'linebg=on,3' "$GUIDE" || {
    echo "FAIL: counted line background controls are not documented" >&2; exit 1;
}

javac -d "$TMP/classes" \
    "$ROOT/tests/parser-smoke/android/graphics/Color.java" \
    "$TEXT_SPAN" \
    "$PARSER" \
    "$READER" \
    "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/ScriptActionBatch.java" \
    "$ROOT/tests/parser-smoke/eu/chainfire/liveboot/shell/MessageScriptReaderSmokeTest.java"
java -Xmx32m -cp "$TMP/classes" eu.chainfire.liveboot.shell.MessageScriptReaderSmokeTest
