package eu.chainfire.liveboot.shell;

public final class ScriptControlBudgetSmokeTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void exhaust(int limit, Check check, String name) {
        for (int i = 0; i < limit; i++) {
            check(check.allow(), name + " rejected action " + (i + 1) + " before its limit");
        }
        check(!check.allow(), name + " accepted an action beyond its limit");
    }

    private interface Check { boolean allow(); }

    public static void main(String[] args) {
        ScriptControlBudget image = new ScriptControlBudget();
        exhaust(ScriptControlBudget.MAX_IMAGE_DECODES, image::allowImageDecode, "image decode");
        ScriptControlBudget liveboot = new ScriptControlBudget();
        exhaust(ScriptControlBudget.MAX_LIVEBOOT_ACTIONS, liveboot::allowLivebootAction, "liveboot action");
        ScriptControlBudget replace = new ScriptControlBudget();
        exhaust(ScriptControlBudget.MAX_REPLACEMENT_ACTIONS, replace::allowReplacementAction, "replacement");
        ScriptControlBudget reset = new ScriptControlBudget();
        exhaust(ScriptControlBudget.MAX_SCREEN_RESET_ACTIONS, reset::allowScreenResetAction, "screen reset");
        ScriptControlBudget total = new ScriptControlBudget();
        exhaust(ScriptControlBudget.MAX_DISPLAY_CONTROL_ACTIONS,
                total::allowDisplayControlAction, "total display control");
        System.out.println("PASS: image, liveboot, replacement, screen-reset and total display-control quotas are exact");
    }
}
