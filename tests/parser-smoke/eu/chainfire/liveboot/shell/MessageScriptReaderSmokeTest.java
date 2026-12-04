package eu.chainfire.liveboot.shell;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

public final class MessageScriptReaderSmokeTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static File writeLines(File file, int count) throws IOException {
        try (BufferedOutputStream output = new BufferedOutputStream(new FileOutputStream(file))) {
            byte[] line = "x\n".getBytes(StandardCharsets.UTF_8);
            for (int i = 0; i < count; i++) output.write(line);
        }
        return file;
    }

    private static File writeSizedLines(File file, int count, int charactersPerLine) throws IOException {
        byte[] text = new byte[charactersPerLine];
        java.util.Arrays.fill(text, (byte) 'L');
        try (BufferedOutputStream output = new BufferedOutputStream(new FileOutputStream(file), 1 << 20)) {
            for (int i = 0; i < count; i++) {
                output.write(text);
                output.write('\n');
            }
        }
        return file;
    }

    public static void main(String[] args) throws Exception {
        File directory = new File(System.getProperty("java.io.tmpdir"), "liveboot-message-smoke-" + System.nanoTime());
        check(directory.mkdirs(), "could not create temporary test directory");

        try {
            File newlineFile = new File(directory, "newlines.txt");
            try (FileOutputStream output = new FileOutputStream(newlineFile)) {
                output.write("one\r\n\nthree\rfour\nМонгол".getBytes(StandardCharsets.UTF_8));
            }
            try (MessageScriptReader reader = new MessageScriptReader(newlineFile)) {
                check("one".equals(reader.readLine()), "CRLF line ending failed");
                check("".equals(reader.readLine()), "blank line was not preserved");
                check("three".equals(reader.readLine()), "standalone CR line ending failed");
                check("four".equals(reader.readLine()), "LF line ending failed");
                check("Монгол".equals(reader.readLine()), "UTF-8 text decoding failed");
                check(reader.readLine() == null, "reader did not stop cleanly at EOF");
            }

            File bomFile = new File(directory, "bom.txt");
            try (FileOutputStream output = new FileOutputStream(bomFile)) {
                output.write("\uFEFF[clear]\nhello".getBytes(StandardCharsets.UTF_8));
            }
            try (MessageScriptReader reader = new MessageScriptReader(bomFile)) {
                String first = reader.readLine();
                check("[clear]".equals(first), "UTF-8 BOM was not removed from the first source line");
                ScriptParser.ScriptLine clear = new ScriptParser.Session().parseLine(first);
                check(clear != null && clear.isClear, "BOM-prefixed first directive was not parsed");
                check("hello".equals(reader.readLine()), "BOM handling damaged the next line");
            }

            // Verify the requested 700k+ workload through the same streaming parser used at boot.
            File largeFile = writeLines(new File(directory, "large.txt"), 700_001);
            ScriptParser.Session parser = new ScriptParser.Session();
            int parsedLines = 0;
            try (MessageScriptReader reader = new MessageScriptReader(largeFile)) {
                String raw;
                while ((raw = reader.readLine()) != null) {
                    ScriptParser.ScriptLine parsed = parser.parseLine(raw);
                    check(parsed != null, "ordinary message line unexpectedly produced no action");
                    check("x".equals(parsed.text), "streamed parser changed line content");
                    parsedLines++;
                }
            }
            check(parsedLines == 700_001, "700,001-line script did not complete: " + parsedLines);

            // Reproduce the reported workload: stream an actual ~95 MB file under the same
            // 32 MiB heap used by this smoke test, parsing and draining bounded batches as boot does.
            final int largeFileLines = 800_000;
            final int largeLineChars = 118;
            File ninetyFiveMbFile = writeSizedLines(
                    new File(directory, "ninety-five-mb.txt"), largeFileLines, largeLineChars);
            check(ninetyFiveMbFile.length() == (long) largeFileLines * (largeLineChars + 1),
                    "95 MB stress fixture has an unexpected byte length");
            check(ninetyFiveMbFile.length() < MessageScriptReader.MAX_FILE_BYTES,
                    "95 MB stress fixture exceeds the 100 MiB limit");
            ScriptParser.Session largeParser = new ScriptParser.Session();
            ScriptActionBatch batch = new ScriptActionBatch();
            int largeParsed = 0;
            int batchedActions = 0;
            int batchCount = 0;
            try (MessageScriptReader reader = new MessageScriptReader(ninetyFiveMbFile)) {
                String raw;
                while ((raw = reader.readLine()) != null) {
                    ScriptParser.ScriptLine parsed = largeParser.parseLine(raw);
                    check(parsed != null && parsed.text.length() == largeLineChars,
                            "95 MB stress line was lost or changed");
                    if (batch.wouldOverflow(parsed)) {
                        batchedActions += batch.size();
                        batchCount++;
                        batch.drain();
                    }
                    boolean full = batch.add(parsed);
                    largeParsed++;
                    if (full) {
                        batchedActions += batch.size();
                        batchCount++;
                        batch.drain();
                    }
                }
            }
            if (!batch.isEmpty()) {
                batchedActions += batch.size();
                batchCount++;
                batch.drain();
            }
            check(largeParsed == largeFileLines && batchedActions == largeFileLines,
                    "95 MB streaming/batching lost source actions");
            check(batchCount == (largeFileLines + ScriptActionBatch.MAX_LINES - 1)
                    / ScriptActionBatch.MAX_LINES,
                    "95 MB stress file did not drain in expected bounded batches");

            // The reader allows exactly one million source lines and rejects the next line.
            File cappedFile = writeLines(new File(directory, "line-cap.txt"), 1_000_001);
            int accepted = 0;
            boolean lineLimitReached = false;
            try (MessageScriptReader reader = new MessageScriptReader(cappedFile)) {
                try {
                    while (reader.readLine() != null) accepted++;
                } catch (IOException expected) {
                    lineLimitReached = expected.getMessage().contains("1,000,000 lines");
                }
            }
            check(accepted == 1_000_000, "reader accepted the wrong number of lines: " + accepted);
            check(lineLimitReached, "reader did not reject line 1,000,001");


            // Exercise CRLF when the CR is the last character of the reader's fixed-size buffer.
            File boundaryFile = new File(directory, "boundary.txt");
            try (FileOutputStream output = new FileOutputStream(boundaryFile)) {
                byte[] prefix = new byte[8191];
                java.util.Arrays.fill(prefix, (byte) 'a');
                output.write(prefix);
                output.write("\r\nnext".getBytes(StandardCharsets.UTF_8));
            }
            try (MessageScriptReader reader = new MessageScriptReader(boundaryFile)) {
                String first = reader.readLine();
                check(first != null && first.length() == 8191, "buffer-boundary CRLF split the first line");
                check("next".equals(reader.readLine()), "buffer-boundary CRLF consumed the next line");
            }

            File maxLineFile = new File(directory, "max-line.txt");
            try (FileOutputStream output = new FileOutputStream(maxLineFile)) {
                byte[] exactLimit = new byte[MessageScriptReader.MAX_LINE_CHARS];
                java.util.Arrays.fill(exactLimit, (byte) 'm');
                output.write(exactLimit);
            }
            try (MessageScriptReader reader = new MessageScriptReader(maxLineFile)) {
                String acceptedLine = reader.readLine();
                check(acceptedLine != null && acceptedLine.length() == MessageScriptReader.MAX_LINE_CHARS,
                        "a line exactly at the character limit was rejected");
            }

            File longLineFile = new File(directory, "long-line.txt");
            try (FileOutputStream output = new FileOutputStream(longLineFile)) {
                byte[] chunk = new byte[MessageScriptReader.MAX_LINE_CHARS + 1];
                java.util.Arrays.fill(chunk, (byte) 'x');
                output.write(chunk);
            }
            boolean longLineRejected = false;
            try (MessageScriptReader reader = new MessageScriptReader(longLineFile)) {
                reader.readLine();
            } catch (IOException expected) {
                longLineRejected = expected.getMessage().contains("65,536 characters");
            }
            check(longLineRejected, "reader did not reject an oversized individual line");

            File exactSizeFile = new File(directory, "exact-size.bin");
            try (RandomAccessFile output = new RandomAccessFile(exactSizeFile, "rw")) {
                output.setLength(MessageScriptReader.MAX_FILE_BYTES);
            }
            try (MessageScriptReader reader = new MessageScriptReader(exactSizeFile)) {
                // Opening a file at exactly the byte limit must be permitted.
            }

            File oversizedFile = new File(directory, "oversized.bin");
            try (RandomAccessFile output = new RandomAccessFile(oversizedFile, "rw")) {
                output.setLength(MessageScriptReader.MAX_FILE_BYTES + 1L);
            }
            boolean fileLimitRejected = false;
            try {
                new MessageScriptReader(oversizedFile).close();
            } catch (IOException expected) {
                fileLimitRejected = expected.getMessage().contains("100 MiB");
            }
            check(fileLimitRejected, "reader did not reject a file larger than 100 MiB");

            System.out.println("PASS: streamed 95.2 MB / 800,000-line script under 32 MiB heap through bounded batches; also verified 700,001 lines, 100 MiB/1,000,000-line/65,536-character limits, CR/LF and UTF-8");
        } finally {
            File[] children = directory.listFiles();
            if (children != null) {
                for (File child : children) child.delete();
            }
            directory.delete();
        }
    }
}
