# Unreleased

## Fixed and added

- Added `scroll_direction=top|bottom`; bottom remains the default. Top mode renders the oldest row at the top and appends new rows downward, scrolling older rows off the top.
- Made screen clears and message-history redraws direction-aware by clearing the actual renderer buffer instead of relying on a screenful of appended blank rows.
- Clipped rendered text to the same horizontal content bounds used by wrapping, and normalized incoming log rows by removing terminal escape/control sequences, expanding tabs, and bounding unusually large rows.
- Fixed queued live-log rows appearing after `[liveboot=off]`, made the live-line counter safe across handler/main-loop threads, and isolated Logcat filters per reader instance.
- Stripped a leading UTF-8 BOM from custom message files so a first-line directive is recognized.
- Avoided partially clipped text rows at display edges and guarded renderer teardown when initialization fails partway through.

# Changelog

## Unreleased — smooth image fades

- Added GPU-driven, image-only fade-in and fade-out transitions with a quintic smoothstep easing curve.
- Added per-image `fadein=` / `fadeout=` durations (0–10,000 ms) and global `image_fade_in_ms` / `image_fade_out_ms` defaults of 600 ms.
- Image replacement cross-fades the outgoing and incoming textures; clearing an image runs its configured fade-out. Only one outgoing texture is retained to bound GPU memory.
- Added parser and easing regression checks; text, progress bars, and non-image directives remain outside the fade system.

## Unreleased — 2026-11-13

- Increase the maximum custom message-script file size to 100 MiB (104,857,600 bytes) and the independent source-line limit to 1,000,000 lines.
- Stream message files one line at a time instead of retaining raw and parsed copies; cap individual lines at 65,536 characters and enforce the byte limit while reading.
- Bound replaceable display history to 1 MiB of text and 65,536 styled spans; cap literal replacement expansion so it cannot exceed the per-line/history budgets.
- Remove the shell-side full message scan from the asynchronous cache warmer, avoiding a second 100 MiB read and unbounded shell line buffering; message images are now warmed on demand.
- Stage the configured TTF/OTF font into `/data/local/tmp/liveboot-font/` synchronously before launching `app_process`.
- Verify staged font copies and permissions, pass staged/fallback paths through environment variables, and log loader exceptions with their messages.
- Initialize Android’s preinstalled Typeface map reflectively before constructing `Runner`, because direct `app_process` startup can bypass normal application-binding initialization.
- Fall back to the bundled `LiveBootMono.ttf` before Android monospace if a configured custom font cannot be loaded.
- Add `line_background=on|off`; when enabled, draw an independent black background behind each displayed/wrapped text row, limited to its measured text width.
- Add host-side smoke checks for font staging and content-sized line-background rendering.
- Log the Typeface map initialization result alongside each font load/fallback result.
- Device validation remains pending for early-boot font access, large-message playback performance, and content-sized line backgrounds.

## v1.0 — 2026-11-11

- Establishes the first public LiveBoot Enhanced release.
- Removes horizontal text alignment support; message text uses the standard left inset.
- Adds bare `[replace]` to replace the most recent displayed message with the next text/progress line.
- Retains parameterized `[replace "old" with "new"]` for literal substitution in retained message history.
- Updates app and module branding to LiveBoot Enhanced v1.0 and credits idklelpigeon.
- Sets the default sample message to a generic boot sequence rather than a device-specific demonstration.
- Adds release documentation, parser smoke tests, and a GitHub Actions build workflow.
- Makes the build script select SDK/JDK/AAPT2 from the local environment and makes the package script verify the newly built runtime APK.

## Earlier project work

Earlier custom module development introduced configurable message playback, image layers, font selection, word colors, highlight rules, progress bars, script timing, and the custom text renderer. Those features are documented in `MESSAGE_GUIDE.md`.


## Font loading correction

- Bundled a static DejaVu Sans Mono TTF as `LiveBootMono.ttf` and selected it in the default module configuration.
- Load with `Typeface.Builder` first on Android 8.0+, falling back to `Typeface.createFromFile` for compatibility.
- Removed Typeface singleton identity checks that could reject an otherwise valid loaded font.
- Validate the font file's location, readability, size, and sfnt signature before loading.
- Write a clear load/fallback result to `/data/local/tmp/liveboot_font_status.log`.
- Normalize packaged font file permissions and test that the font and license are present.


## Large-script runtime safety and performance

- Batch consecutive text/progress updates (64 actions / 256 Ki UTF-16 characters maximum) to reduce Handler synchronization and renderer lock traffic.
- Replace per-line `ArrayList.remove(0)` shifts with deque front eviction in the visible text and edit-history buffers.
- Add constant-time batch append to the text renderer so one batch trims and unlocks once; intermediate off-screen rows do not each trigger a renderer handoff.
- Skip redundant consecutive image decode/GL upload requests when the image name, layer, and fade settings are unchanged; explicit waits allow an intentional replay.
- Add a configurable total playback deadline (`message_timeout_ms`, default 180 seconds, maximum 600 seconds) and cooperative 1 ms batch yields.
- Add a 700,001-action batching regression test to verify ordering/count preservation and strict per-batch memory bounds.
- Add a plain-text parser fast path and primitive color metadata arrays for styled lines, avoiding per-character boxed `Integer`/`Boolean` allocations.
- Render ordinary single-color rows with `Paint.breakText`, avoiding full-line per-character width/color arrays and materializing only the last visible rows of very long wrapped lines.
- Bound multi-span wrapping to the visible-row window so one maximum-length highlighted line cannot create tens of thousands of temporary renderer objects.
- Bypass directive regular expressions for ordinary text lines, and add a hard 5-second watchdog for a stalled render-handler handoff.
- Log message playback progress every 50,000 source lines without logging the message contents.


## Current source rework — large-script stability and scripted controls

- Preserved 100 MiB streaming message input, the 1,000,000-source-line limit and the 65,536-character per-line guard.
- Kept bounded 64-line / 256 KiB text batching, deque-based display-history eviction, a finite playback deadline and handler watchdog to avoid per-line UI handoff storms.
- Restored configurable smooth image fade-in/fade-out transitions with two-texture cross-fades and per-image overrides.
- Added `[liveboot]` to reveal the existing original LiveBoot logcat/dmesg stream at a script-selected point, with native, green, white, rainbow and off modes.
- Added per-line `[linebg=on/off/default]` controls and bounded counted overrides such as `[linebg=on,3]`.
- Added parser, color-mode and renderer regression tests for the new controls.
- Added explicit per-playback quotas for image decodes, LiveBoot switches, replacements, screen resets and total display-control actions; excess control directives are skipped while text continues.
- Capped pathological per-line text styling at 4,096 spans while preserving the complete original text.
- Added a 95.2 MB / 800,000-line end-to-end reader/parser/batcher stress fixture running under a 32 MiB Java heap.
