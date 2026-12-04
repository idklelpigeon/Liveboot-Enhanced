package eu.chainfire.liveboot.shell;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Bounded UTF-8 reader for custom message scripts.
 *
 * <p>It enforces independent file-byte, source-line-count, and per-line character limits. It
 * reads with a fixed-size buffer and returns one logical line at a time, so a large script does
 * not need to be copied into an in-memory list before playback begins.
 */
final class MessageScriptReader implements Closeable {
    static final long MAX_FILE_BYTES = 100L * 1024L * 1024L;
    static final int MAX_FILE_LINES = 1_000_000;
    static final int MAX_LINE_CHARS = 65_536;
    private static final int BUFFER_CHARS = 8192;

    private final BufferedReader mReader;
    private final char[] mBuffer = new char[BUFFER_CHARS];
    private int mPosition;
    private int mLimit;
    private int mLinesRead;
    private boolean mEndOfInput;
    private boolean mSkipLineFeed;
    private boolean mFirstLine = true;

    MessageScriptReader(File file) throws IOException {
        if (file == null || !file.isFile()) {
            throw new IOException("Message script is not a regular file");
        }
        long fileBytes = file.length();
        if (fileBytes > MAX_FILE_BYTES) {
            throw new IOException("Message script exceeds 100 MiB (104,857,600 bytes)");
        }

        InputStream input = new SizeLimitedInputStream(new FileInputStream(file), MAX_FILE_BYTES);
        mReader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8), BUFFER_CHARS);
    }

    /**
     * Read the next line, accepting LF, CRLF, and CR line endings. A final unterminated line is
     * returned normally. Returns null only after the complete file has been consumed.
     */
    String readLine() throws IOException {
        StringBuilder line = null;
        int lineLength = 0;
        boolean hasContent = false;

        while (true) {
            if (mPosition >= mLimit) {
                if (mEndOfInput) {
                    return hasContent ? finishLine(line == null ? "" : line.toString()) : null;
                }
                int count = mReader.read(mBuffer, 0, mBuffer.length);
                if (count < 0) {
                    mEndOfInput = true;
                    continue;
                }
                if (count == 0) continue;
                mPosition = 0;
                mLimit = count;
            }

            // A CR may be followed by LF in the next buffer. Treat CRLF as one terminator.
            if (mSkipLineFeed) {
                if (mBuffer[mPosition] == '\n') mPosition++;
                mSkipLineFeed = false;
                if (mPosition >= mLimit) continue;
            }

            int start = mPosition;
            while (mPosition < mLimit && mBuffer[mPosition] != '\n' && mBuffer[mPosition] != '\r') {
                mPosition++;
            }

            int count = mPosition - start;
            if (count > 0) {
                if (count > MAX_LINE_CHARS - lineLength) {
                    throw new IOException("Message script line exceeds 65,536 characters");
                }
                if (line == null) line = new StringBuilder(Math.min(MAX_LINE_CHARS, lineLength + count));
                line.append(mBuffer, start, count);
                lineLength += count;
                hasContent = true;
            }

            if (mPosition < mLimit) {
                char terminator = mBuffer[mPosition++];
                if (terminator == '\r') mSkipLineFeed = true;
                return finishLine(line == null ? "" : line.toString());
            }
        }
    }

    private String finishLine(String line) throws IOException {
        if (mLinesRead >= MAX_FILE_LINES) {
            throw new IOException("Message script exceeds 1,000,000 lines");
        }
        mLinesRead++;
        // UTF-8 files edited or exported by some desktop tools may start with a BOM. It is not
        // message content and would otherwise prevent a first-line directive such as [clear]
        // from matching. Strip it once, without affecting any later literal U+FEFF characters.
        if (mFirstLine) {
            mFirstLine = false;
            if (line.length() > 0 && line.charAt(0) == '\uFEFF') return line.substring(1);
        }
        return line;
    }

    @Override
    public void close() throws IOException {
        mReader.close();
    }

    /** Also enforces the limit if the file grows after the initial length check. */
    private static final class SizeLimitedInputStream extends FilterInputStream {
        private final long mMaxBytes;
        private long mBytesRead;

        SizeLimitedInputStream(InputStream input, long maxBytes) {
            super(input);
            mMaxBytes = maxBytes;
        }

        @Override
        public int read() throws IOException {
            int value = in.read();
            if (value >= 0) recordBytes(1);
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (buffer == null) throw new NullPointerException("buffer");
            if (offset < 0 || length < 0 || length > buffer.length - offset) {
                throw new IndexOutOfBoundsException();
            }
            if (length == 0) return 0;
            long remaining = mMaxBytes - mBytesRead;
            int allowed = (int) Math.min((long) length, Math.max(1L, remaining + 1L));
            int count = in.read(buffer, offset, allowed);
            if (count > 0) recordBytes(count);
            return count;
        }

        private void recordBytes(int count) throws IOException {
            if (count > mMaxBytes - mBytesRead) {
                throw new IOException("Message script exceeds 100 MiB (104,857,600 bytes)");
            }
            mBytesRead += count;
        }
    }
}
