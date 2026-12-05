package com.udpprojects.proxy.logging;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Console + rotating file logger.
 * Automatically opens a new numbered log file (e.g. proxy-1.log, proxy-2.log, ...)
 * whenever the current file reaches maxFileBytes.
 */
public class ProxyLogger implements AutoCloseable {

    public static final long DEFAULT_MAX_FILE_BYTES = 5L * 1024 * 1024; // 5 MB

    private static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final int NEWLINE_BYTES = System.lineSeparator().getBytes(StandardCharsets.UTF_8).length;

    private final Path logsDir;
    private final String baseName;
    private final String extension;
    private final long maxFileBytes;

    private int fileIndex;
    private Path logFilePath;
    private BufferedWriter writer;
    private long currentFileBytes;
    private boolean closed;

    public ProxyLogger(Path logsDir, String fileName) throws IOException {
        this(logsDir, fileName, DEFAULT_MAX_FILE_BYTES);
    }

    public ProxyLogger(Path logsDir, String fileName, long maxFileBytes) throws IOException {
        if (maxFileBytes <= 0) {
            throw new IllegalArgumentException("maxFileBytes must be positive: " + maxFileBytes);
        }
        Files.createDirectories(logsDir);
        this.logsDir = logsDir;
        this.maxFileBytes = maxFileBytes;

        int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex > 0) {
            this.baseName = fileName.substring(0, dotIndex);
            this.extension = fileName.substring(dotIndex);
        } else {
            this.baseName = fileName;
            this.extension = ".log";
        }

        openNextAvailableFile();
        writeLineToFile("=== Session started (" + logFilePath.getFileName() + ") ===");
    }

    public synchronized Path getLogFilePath() {
        return logFilePath;
    }

    public synchronized void info(String message) {
        String formatted = format("INFO", message);
        System.out.println(formatted);
        writeLineToFile(formatted);
    }

    public synchronized void warn(String message) {
        String formatted = format("WARN", message);
        System.err.println(formatted);
        writeLineToFile(formatted);
    }

    public synchronized void error(String message) {
        String formatted = format("ERROR", message);
        System.err.println(formatted);
        writeLineToFile(formatted);
    }

    private String format(String level, String message) {
        return LocalDateTime.now().format(TIMESTAMP_FORMAT) + " [" + level + "] " + message;
    }

    private void writeLineToFile(String line) {
        if (closed) {
            return;
        }
        try {
            long lineBytes = line.getBytes(StandardCharsets.UTF_8).length + NEWLINE_BYTES;
            if (currentFileBytes + lineBytes > maxFileBytes && currentFileBytes > 0) {
                rotateFile();
            }
            writer.write(line);
            writer.newLine();
            writer.flush();
            currentFileBytes += lineBytes;
        } catch (IOException e) {
            System.err.println("Failed to write to log file '" + logFilePath + "': " + e.getMessage());
        }
    }

    private void openNextAvailableFile() throws IOException {
        fileIndex = 1;
        while (true) {
            Path candidate = resolveIndexedFile(fileIndex);
            if (!Files.exists(candidate) || Files.size(candidate) < maxFileBytes) {
                openWriter(candidate);
                return;
            }
            fileIndex++;
        }
    }

    private void rotateFile() throws IOException {
        Path previousFile = logFilePath;
        writer.flush();
        writer.close();

        do {
            fileIndex++;
            logFilePath = resolveIndexedFile(fileIndex);
        } while (Files.exists(logFilePath) && Files.size(logFilePath) >= maxFileBytes);

        openWriter(logFilePath);
        String notice = format(
                "INFO",
                "[LOG ROTATED] " + previousFile.getFileName() + " full -> switched to " + logFilePath.getFileName()
        );
        System.out.println(notice);
        writer.write(notice);
        writer.newLine();
        writer.flush();
        currentFileBytes += notice.getBytes(StandardCharsets.UTF_8).length + NEWLINE_BYTES;
    }

    private void openWriter(Path path) throws IOException {
        this.logFilePath = path;
        this.currentFileBytes = Files.exists(path) ? Files.size(path) : 0;
        this.writer = Files.newBufferedWriter(
                path,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
        );
    }

    private Path resolveIndexedFile(int index) {
        return logsDir.resolve(baseName + "-" + index + extension);
    }

    @Override
    public synchronized void close() throws IOException {
        if (closed) {
            return;
        }
        writeLineToFile("=== Session ended ===");
        closed = true;
        writer.close();
    }
}
