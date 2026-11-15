package eu.chainfire.liveboot.shell;

/** Per-playback quotas for directives that cause non-text work or mutate the display. */
final class ScriptControlBudget {
    static final int MAX_IMAGE_DECODES = 256;
    static final int MAX_LIVEBOOT_ACTIONS = 64;
    static final int MAX_REPLACEMENT_ACTIONS = 128;
    static final int MAX_SCREEN_RESET_ACTIONS = 64;
    static final int MAX_DISPLAY_CONTROL_ACTIONS = 4096;

    private int mImageDecodes;
    private int mLivebootActions;
    private int mReplacementActions;
    private int mScreenResetActions;
    private int mDisplayControlActions;

    boolean allowImageDecode() { return ++mImageDecodes <= MAX_IMAGE_DECODES; }
    boolean allowLivebootAction() { return ++mLivebootActions <= MAX_LIVEBOOT_ACTIONS; }
    boolean allowReplacementAction() { return ++mReplacementActions <= MAX_REPLACEMENT_ACTIONS; }
    boolean allowScreenResetAction() { return ++mScreenResetActions <= MAX_SCREEN_RESET_ACTIONS; }
    boolean allowDisplayControlAction() {
        return ++mDisplayControlActions <= MAX_DISPLAY_CONTROL_ACTIONS;
    }
}
