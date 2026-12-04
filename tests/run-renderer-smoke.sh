#!/bin/sh
set -eu
ROOT="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT HUP INT TERM

javac -d "$TMP/classes" \
    "$ROOT/tests/renderer-smoke/android/graphics/Bitmap.java" \
    "$ROOT/tests/renderer-smoke/android/graphics/Canvas.java" \
    "$ROOT/tests/renderer-smoke/android/graphics/Paint.java" \
    "$ROOT/tests/renderer-smoke/android/graphics/Typeface.java" \
    "$ROOT/tests/renderer-smoke/eu/chainfire/libcfsurface/gl/GLTextureManager.java" \
    "$ROOT/tests/renderer-smoke/eu/chainfire/libcfsurface/gl/GLPicture.java" \
    "$ROOT/tests/renderer-smoke/eu/chainfire/libcfsurface/gl/GLHelper.java" \
    "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/TextSpan.java" \
    "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/DisplayTextSanitizer.java" \
    "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/SpanTextManager.java" \
    "$ROOT/tests/renderer-smoke/eu/chainfire/liveboot/shell/SpanTextManagerSmokeTest.java" \
    "$ROOT/tests/renderer-smoke/eu/chainfire/liveboot/shell/DisplayTextSanitizerSmokeTest.java"
java -Xmx32m -cp "$TMP/classes" eu.chainfire.liveboot.shell.SpanTextManagerSmokeTest
java -Xmx32m -cp "$TMP/classes" eu.chainfire.liveboot.shell.DisplayTextSanitizerSmokeTest
