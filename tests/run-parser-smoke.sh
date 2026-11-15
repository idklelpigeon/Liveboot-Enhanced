#!/bin/sh
set -eu
ROOT="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT HUP INT TERM

javac -d "$TMP/classes" \
    "$ROOT/tests/parser-smoke/android/graphics/Color.java" \
    "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/TextSpan.java" \
    "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/ImageFade.java" \
    "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/ScriptParser.java" \
    "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/LivebootColorMode.java" \
    "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/ScriptActionBatch.java" \
    "$ROOT/liveboot/liveBootAni2/src/main/java/eu/chainfire/liveboot/shell/ScriptControlBudget.java" \
    "$ROOT/tests/parser-smoke/eu/chainfire/liveboot/shell/ParserSmokeTest.java" \
    "$ROOT/tests/parser-smoke/eu/chainfire/liveboot/shell/ImageFadeSmokeTest.java" \
    "$ROOT/tests/parser-smoke/eu/chainfire/liveboot/shell/ScriptActionBatchSmokeTest.java" \
    "$ROOT/tests/parser-smoke/eu/chainfire/liveboot/shell/LivebootColorModeSmokeTest.java" \
    "$ROOT/tests/parser-smoke/eu/chainfire/liveboot/shell/ScriptControlBudgetSmokeTest.java"

java -Xmx32m -cp "$TMP/classes" eu.chainfire.liveboot.shell.ParserSmokeTest
java -Xmx32m -cp "$TMP/classes" eu.chainfire.liveboot.shell.ImageFadeSmokeTest
java -Xmx32m -cp "$TMP/classes" eu.chainfire.liveboot.shell.ScriptActionBatchSmokeTest
java -Xmx32m -cp "$TMP/classes" eu.chainfire.liveboot.shell.LivebootColorModeSmokeTest
java -Xmx32m -cp "$TMP/classes" eu.chainfire.liveboot.shell.ScriptControlBudgetSmokeTest
