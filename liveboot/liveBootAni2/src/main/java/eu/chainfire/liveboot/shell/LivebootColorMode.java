/* Copyright (C) 2011-2024 Jorrit "Chainfire" Jongma
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package eu.chainfire.liveboot.shell;

/** Pure color selection for the scripted [liveboot] action. */
final class LivebootColorMode {
    private static final int[] RAINBOW = new int[] {
            0xFFFF3B30, // red
            0xFFFF9500, // orange
            0xFFFFCC00, // yellow
            0xFF34C759, // green
            0xFF00C7BE, // teal
            0xFF007AFF, // blue
            0xFFAF52DE  // purple
    };

    private LivebootColorMode() { }

    static int apply(int mode, int originalColor, int lineIndex) {
        switch (mode) {
            case ScriptParser.LIVEBOOT_GREEN:
                return 0xFF00FF00;
            case ScriptParser.LIVEBOOT_WHITE:
                return 0xFFFFFFFF;
            case ScriptParser.LIVEBOOT_RAINBOW:
                int paletteIndex = lineIndex % RAINBOW.length;
                if (paletteIndex < 0) paletteIndex += RAINBOW.length;
                return RAINBOW[paletteIndex];
            case ScriptParser.LIVEBOOT_ORIGINAL:
            default:
                return originalColor;
        }
    }

    static int rainbowSize() {
        return RAINBOW.length;
    }
}
