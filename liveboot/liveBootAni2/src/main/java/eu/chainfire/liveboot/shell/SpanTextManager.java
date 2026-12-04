package eu.chainfire.liveboot.shell;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

import eu.chainfire.libcfsurface.gl.GLHelper;
import eu.chainfire.libcfsurface.gl.GLPicture;
import eu.chainfire.libcfsurface.gl.GLTextureManager;

/**
 * Text renderer for the overlay. Replaces libcfsurface's GLTextManager, which could only color a
 * whole line and which placed each line's baseline from that line's own glyph bounds.
 *
 * <p>Differences that matter:
 * <ul>
 *   <li>Lines are lists of colored spans, so single words can have their own color.</li>
 *   <li>The baseline comes from the font's metrics, so every line sits at the same height for any
 *       font, and the text size is reduced if a font's ascent+descent would not fit in a line.</li>
 *   <li>Wrapping breaks at spaces when possible.</li>
 *   <li>GL textures are only created and deleted on the render thread (draw()).</li>
 * </ul>
 */
final class SpanTextManager {
    private static final class Line {
        final List<TextSpan> spans;
        final boolean lineBackground;
        Bitmap bitmap;
        GLPicture picture;

        Line(List<TextSpan> spans, boolean lineBackground) {
            this.spans = spans;
            this.lineBackground = lineBackground;
        }
    }

    private final GLTextureManager mTextureManager;
    private final GLHelper mHelper;
    private final Paint mPaint = new Paint();
    private final Paint mLineBackgroundPaint = new Paint();
    private final ReentrantLock mLock = new ReentrantLock(true);
    private final ArrayDeque<Line> mLines = new ArrayDeque<>();
    /** Pictures/bitmaps released by add()/resize(); freed on the GL thread in draw(). */
    private final ArrayDeque<Line> mGarbage = new ArrayDeque<>();

    private Typeface mTypeface;
    private int mRequestedTextSize;
    private int mWidth;
    private int mHeight;
    private int mLineHeight;
    private int mLineCount;
    private int mHorizontalPadding;
    private float mBaseline;
    private boolean mWordWrap = true;
    /** False keeps the original bottom-up LiveBoot layout; true uses chronological top-down flow. */
    private boolean mScrollFromTop = false;
    private final boolean mLineBackground;

    SpanTextManager(GLTextureManager textureManager, GLHelper helper, int width, int height,
                    int lineHeight, Typeface typeface, int textSize, boolean lineBackground) {
        mTextureManager = textureManager;
        mHelper = helper;
        mTypeface = typeface == null ? Typeface.MONOSPACE : typeface;
        mRequestedTextSize = textSize;
        mLineBackground = lineBackground;
        mLineBackgroundPaint.setColor(0xFF000000);
        mLineBackgroundPaint.setStyle(Paint.Style.FILL);
        mLineBackgroundPaint.setAntiAlias(false);
        mPaint.setAntiAlias(true);
        mPaint.setSubpixelText(true);
        resize(width, height, lineHeight);
    }

    /**
     * Line height needed for a given pixel text size in the given font, so that a requested
     * text_size is honored for tall fonts as well as for the built-in monospace one.
     */
    static int lineHeightFor(Typeface typeface, int textSize) {
        Paint paint = new Paint();
        paint.setTypeface(typeface == null ? Typeface.MONOSPACE : typeface);
        paint.setTextSize(Math.max(1, textSize));
        Paint.FontMetrics fm = paint.getFontMetrics();
        int content = (int) Math.ceil(fm.descent - fm.ascent);
        return Math.max(1, content + Math.max(2, (int) Math.ceil(textSize * 0.1f)));
    }

    void resize(int width, int height, int lineHeight) {
        mLock.lock();
        try {
            if (width >= 0) mWidth = width;
            if (height >= 0) mHeight = height;
            if (lineHeight > 0) mLineHeight = lineHeight;
            if (mHeight > 0 && mLineHeight > mHeight) mLineHeight = mHeight;
            mLineHeight = Math.max(1, mLineHeight);
            // Only retain complete rows. Using ceil() stores a partly clipped row at one edge,
            // and the clipped edge changes when the scrolling direction is switched.
            mLineCount = Math.max(1, mHeight > 0 ? mHeight / mLineHeight : 1);
            applyTextSettings();
            for (Line line : mLines) release(line); // bitmaps are regenerated lazily at the new size
            trim();
        } finally {
            mLock.unlock();
        }
    }

    private void applyTextSettings() {
        mPaint.setTypeface(mTypeface);
        // Same automatic size as the original renderer unless a size was requested.
        int size = mRequestedTextSize > 0 ? mRequestedTextSize : (int) Math.ceil(mLineHeight / 1.2f);
        size = Math.max(1, size);
        mPaint.setTextSize(size);
        Paint.FontMetrics fm = mPaint.getFontMetrics();
        float content = fm.descent - fm.ascent;
        if (content > mLineHeight && content > 0) {
            // The font is taller than the line: scale down until ascent+descent fits.
            size = Math.max(1, (int) Math.floor(size * (mLineHeight / content)));
            mPaint.setTextSize(size);
            fm = mPaint.getFontMetrics();
            content = fm.descent - fm.ascent;
        }
        // Constant baseline for every line, balanced vertically within the line box.
        mBaseline = (mLineHeight - content) / 2.0f - fm.ascent;
        mHorizontalPadding = Math.max(1, mLineHeight / 4);
        mPaint.setColor(Color_WHITE);
        mPaint.setShadowLayer(1.0f, 1.0f, 1.0f, 0xFF000000);
    }

    private static final int Color_WHITE = 0xFFFFFFFF;

    void setWordWrap(boolean wordWrap) {
        mLock.lock();
        try {
            mWordWrap = wordWrap;
        } finally {
            mLock.unlock();
        }
    }

    /** Select the edge where the first line is placed and the direction new lines flow. */
    void setScrollFromTop(boolean scrollFromTop) {
        mLock.lock();
        try {
            mScrollFromTop = scrollFromTop;
        } finally {
            mLock.unlock();
        }
    }

    // ---- adding text ----

    void add(String text, int color, boolean wordWrap) {
        add(TextSpan.single(text == null ? "" : text, color), wordWrap);
    }

    void add(String text, int color, boolean wordWrap, boolean lineBackground) {
        add(TextSpan.single(text == null ? "" : text, color), wordWrap, lineBackground);
    }

    /** Add one logical line (which may wrap into several display lines). */
    void add(List<TextSpan> spans, boolean wordWrap) {
        add(spans, wordWrap, mLineBackground);
    }

    /** Add a logical line with an explicit background choice, inherited by every wrapped row. */
    void add(List<TextSpan> spans, boolean wordWrap, boolean lineBackground) {
        if (spans == null) return;
        mLock.lock();
        try {
            appendLocked(spans, wordWrap, lineBackground);
            trim();
        } finally {
            mLock.unlock();
        }
    }

    /** Append a bounded group of message rows under one lock; intermediate rows need not be drawn. */
    void addAll(List<List<TextSpan>> batch, boolean wordWrap) {
        addAll(batch, null, wordWrap);
    }

    /** Batch append with a per-logical-line background flag. Missing flags use the global default. */
    void addAll(List<List<TextSpan>> batch, boolean[] backgrounds, boolean wordWrap) {
        if (batch == null || batch.isEmpty()) return;
        mLock.lock();
        try {
            for (int i = 0; i < batch.size(); i++) {
                List<TextSpan> spans = batch.get(i);
                if (spans != null) {
                    boolean background = backgrounds != null && i < backgrounds.length
                            ? backgrounds[i] : mLineBackground;
                    appendLocked(spans, wordWrap, background);
                }
            }
            trim();
        } finally {
            mLock.unlock();
        }
    }

    /** Clear the visible buffer without inserting directional blank rows. */
    void clear() {
        mLock.lock();
        try {
            for (Line line : mLines) release(line);
            mLines.clear();
        } finally {
            mLock.unlock();
        }
    }

    /** Append one viewport of blank rows, preserving [fill]'s scroll-through behavior. */
    void fill() {
        mLock.lock();
        try {
            for (int i = 0; i < mLineCount; i++) {
                mLines.addLast(new Line(new ArrayList<TextSpan>(), false));
            }
            trim();
        } finally {
            mLock.unlock();
        }
    }

    private void appendLocked(List<TextSpan> spans, boolean wordWrap, boolean lineBackground) {
        if (spans.isEmpty()) {
            mLines.addLast(new Line(new ArrayList<TextSpan>(), lineBackground));
            return;
        }
        if (spans.size() == 1) {
            TextSpan span = spans.get(0);
            if (span.text.length() == 0) {
                mLines.addLast(new Line(new ArrayList<TextSpan>(), lineBackground));
            } else {
                wrapSingleColor(span.text, span.color, wordWrap, lineBackground);
            }
            return;
        }
        String plain = TextSpan.plain(spans);
        if (plain.length() == 0) {
            mLines.addLast(new Line(new ArrayList<TextSpan>(), lineBackground));
        } else {
            int[] colors = TextSpan.colorPerChar(spans);
            wrapInto(plain, colors, wordWrap, lineBackground);
        }
    }

    /**
     * Fast path for ordinary one-color rows. Paint.breakText avoids allocating a float width for
     * every character. Only the last visible rows are materialized for a very long wrapped line.
     */
    private void wrapSingleColor(String plain, int color, boolean wordWrap, boolean lineBackground) {
        final int n = plain.length();
        final int firstNewline = plain.indexOf('\n');
        // The common case is one short row that fits on screen. Avoid allocating the two ring
        // arrays entirely; this path handles the overwhelming majority of boot log messages.
        if (firstNewline < 0) {
            int fit = mPaint.breakText(plain, 0, n, true,
                    Math.max(1.0f, mWidth - (mHorizontalPadding * 2)), null);
            if (fit >= n) {
                mLines.addLast(new Line(TextSpan.single(plain, color), lineBackground));
                return;
            }
            if (!wordWrap) {
                int end = Math.max(1, fit);
                mLines.addLast(new Line(TextSpan.single(plain.substring(0, Math.min(n, end)), color), lineBackground));
                return;
            }
        }
        final int capacity = Math.max(1, Math.min(mLineCount, n + 1));
        final int[] starts = new int[capacity];
        final int[] ends = new int[capacity];
        final float available = Math.max(1.0f, mWidth - (mHorizontalPadding * 2));
        int total = 0;
        int start = 0;

        while (start <= n) {
            int newline = plain.indexOf('\n', start);
            int limit = newline >= 0 ? newline : n;
            int fit = mPaint.breakText(plain, start, limit, true, available, null);
            int end = start + fit;
            if (end == start && start < limit) end = start + 1;

            int cut = end;
            int next;
            boolean overflow = end < limit;
            if (overflow) {
                if (wordWrap) {
                    int space = plain.lastIndexOf(' ', end - 1);
                    if (space > start) cut = space;
                }
                next = cut;
                while (next < limit && plain.charAt(next) == ' ') next++;
            } else {
                next = newline < 0 ? n : newline + 1;
            }

            int slot = total % capacity;
            starts[slot] = start;
            ends[slot] = cut;
            total++;

            if (overflow && !wordWrap) break;
            if (next >= n) break;
            if (next <= start) next = start + 1; // defensive progress guarantee
            start = next;
        }

        int keep = Math.min(total, capacity);
        // If this one logical line creates at least a full screen of wrapped rows, every old
        // visible row is displaced. Drop them once rather than allocating all intermediate rows.
        if (total >= mLineCount) {
            while (!mLines.isEmpty()) release(mLines.removeFirst());
        }
        int first = total - keep;
        for (int i = 0; i < keep; i++) {
            int slot = (first + i) % capacity;
            int from = starts[slot];
            int to = ends[slot];
            List<TextSpan> row = from == to ? new ArrayList<TextSpan>()
                    : TextSpan.single(plain.substring(from, to), color);
            mLines.addLast(new Line(row, lineBackground));
        }
    }

    private void wrapInto(String plain, int[] colors, boolean wordWrap, boolean lineBackground) {
        final float available = Math.max(1.0f, mWidth - (mHorizontalPadding * 2));
        final int n = plain.length();
        final float[] widths = new float[n];
        mPaint.getTextWidths(plain, 0, n, widths);

        // Keep only the display rows that can still be visible. A single 65,536-character line
        // with inline colors/highlights must not create tens of thousands of temporary Line objects.
        final int capacity = Math.max(1, Math.min(mLineCount, n + 1));
        final int[] starts = new int[capacity];
        final int[] ends = new int[capacity];
        int total = 0;
        int start = 0;
        while (start <= n) {
            int newline = plain.indexOf('\n', start);
            int limit = newline >= 0 ? newline : n;

            int end = start;
            float used = 0.0f;
            while (end < limit && (used + widths[end] <= available || end == start)) {
                used += widths[end];
                end++;
            }

            int cut = end;
            int next;
            boolean overflow = end < limit;
            if (overflow) {
                if (wordWrap) {
                    int space = -1;
                    for (int i = end; i > start; i--) {
                        if (plain.charAt(i - 1) == ' ') { space = i - 1; break; }
                    }
                    if (space > start) cut = space;
                }
                next = cut;
                while (next < limit && plain.charAt(next) == ' ') next++;
            } else {
                next = newline < 0 ? n : newline + 1;
            }

            int slot = total % capacity;
            starts[slot] = start;
            ends[slot] = cut;
            total++;

            if (overflow && !wordWrap) break;
            if (!overflow && newline < 0) break;
            if (next >= n) break;
            if (next <= start) next = start + 1; // defensive progress guarantee
            start = next;
        }

        int keep = Math.min(total, capacity);
        if (total >= mLineCount) {
            while (!mLines.isEmpty()) release(mLines.removeFirst());
        }
        int first = total - keep;
        for (int i = 0; i < keep; i++) {
            int slot = (first + i) % capacity;
            mLines.addLast(new Line(TextSpan.fromChars(plain, colors, starts[slot], ends[slot]), lineBackground));
        }
    }

    private void trim() {
        while (mLines.size() > mLineCount) release(mLines.removeFirst());
    }

    /** Drop the GL/bitmap resources of a line; actual freeing happens on the render thread. */
    private void release(Line line) {
        if (line.bitmap != null || line.picture != null) mGarbage.addLast(copyResources(line));
        line.bitmap = null;
        line.picture = null;
    }

    private static Line copyResources(Line line) {
        Line holder = new Line(null, false);
        holder.bitmap = line.bitmap;
        holder.picture = line.picture;
        return holder;
    }

    private void freeGarbage() {
        for (Line garbage : mGarbage) {
            if (garbage.picture != null) garbage.picture.destroy();
            if (garbage.bitmap != null && !garbage.bitmap.isRecycled()) garbage.bitmap.recycle();
        }
        mGarbage.clear();
    }

    // ---- drawing (GL thread) ----

    void draw() {
        draw(1.0f);
    }

    void draw(float alpha) {
        mLock.lock();
        try {
            freeGarbage();
            int y = mScrollFromTop ? 0 : mHeight - mLineHeight;
            Iterator<Line> iterator = mScrollFromTop
                    ? mLines.iterator() : mLines.descendingIterator();
            while (iterator.hasNext()) {
                Line line = iterator.next();
                if (line.spans != null && line.spans.size() > 0) {
                    if (line.bitmap == null) line.bitmap = render(line);
                    if (line.picture == null) line.picture = new GLPicture(mTextureManager, line.bitmap);
                    mHelper.draw(line.picture, 0, y, mWidth, mLineHeight, GLPicture.AlphaType.IMAGE, alpha);
                }
                y += mScrollFromTop ? mLineHeight : -mLineHeight;
            }
        } finally {
            mLock.unlock();
        }
    }

    private Bitmap render(Line line) {
        Bitmap bitmap = Bitmap.createBitmap(Math.max(1, mWidth), mLineHeight, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);

        float[] spanWidths = new float[line.spans.size()];
        float textWidth = 0.0f;
        for (int i = 0; i < spanWidths.length; i++) {
            spanWidths[i] = mPaint.measureText(line.spans.get(i).text);
            textWidth += spanWidths[i];
        }
        float x = mHorizontalPadding;

        // Every wrapped display row gets its own content-sized rectangle. The bitmap remains
        // full-width for the existing GL pipeline, but pixels outside this rectangle stay
        // transparent so image backgrounds remain visible after the text ends.
        if (line.lineBackground && textWidth > 0.0f) {
            float horizontalPadding = Math.max(1.0f, mPaint.getTextSize() * 0.10f);
            float left = Math.max(0.0f, x - horizontalPadding);
            float right = Math.min((float) mWidth, x + textWidth + horizontalPadding);
            if (right > left) {
                canvas.drawRect(left, 0.0f, right, (float) mLineHeight, mLineBackgroundPaint);
            }
        }

        // breakText()/getTextWidths() determine wrapping, but complex shaping and unusually wide
        // fallback glyphs can still advance slightly farther when Canvas draws the text. Keep the
        // text inside the same horizontal content box used by the wrapper.
        canvas.clipRect(x, 0.0f, Math.max(x, mWidth - mHorizontalPadding), (float) mLineHeight);
        for (int i = 0; i < spanWidths.length; i++) {
            TextSpan span = line.spans.get(i);
            mPaint.setColor(span.color);
            canvas.drawText(span.text, x, mBaseline, mPaint);
            x += spanWidths[i];
        }
        mPaint.setColor(Color_WHITE);
        return bitmap;
    }

    void destroy() {
        mLock.lock();
        try {
            for (Line line : mLines) release(line);
            mLines.clear();
            freeGarbage();
        } finally {
            mLock.unlock();
        }
    }
}
