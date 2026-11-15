# LiveBoot images

Place PNG, JPG/JPEG, or WebP images directly in this directory (no subfolders).

Use `[image=filename.png]` in a message file to display an image. Layer defaults to `image_layer=` in `config/settings.conf`. Per-image overrides: `[image=filename.png,behind]` and `[image=filename.png,front]`. Per-image animation overrides are supported with `fadein=milliseconds` and `fadeout=milliseconds`, for example `[image=logo.png,fadein=800,fadeout=1200,front]`. Defaults are configured by `image_fade_in_ms=600` and `image_fade_out_ms=600`; durations are clamped to 0-10000 ms, and 0 disables that fade. The outgoing image uses its own fade-out duration when another image is selected or `[image=none]` / `[image=clear]` is used. `[image=none]` or `[image=clear]` removes the current image after its fade-out completes.

Use a full-display canvas such as 1080x2400 for the Galaxy S21. With matching source and GL viewport dimensions, `image_fit=cover` maps the full canvas without aspect-ratio crop. For different dimensions, `cover` fills and crops, `contain` fits the whole image with empty margins, and `stretch` fills the screen even if it distorts aspect ratio.

For `front` overlays, transparent PNG is recommended; opaque JPG/PNG will cover text wherever the photo is opaque. The post-fs-data hook starts the renderer early and warms referenced image data concurrently; it does not pause boot while reading large image files.
