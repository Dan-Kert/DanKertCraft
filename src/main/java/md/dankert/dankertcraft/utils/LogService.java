package md.dankert.dankertcraft.utils;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * LogService — единая система логирования (консоль + файл + просмотр UI)
 * Объединяет идеи Logger и LogService и предоставляет простой API.
 */
public class LogService {
    public enum Level { DEBUG, INFO, WARN, ERROR }

    private static Level minimumLevel = Level.INFO;
    private static boolean logToFile = false;
    private static String logFilePath = null;
    private static PrintWriter fileWriter = null;

    private static final BlockingQueue<LogEntry> QUEUE = new LinkedBlockingQueue<>(1000);
    private static volatile boolean running = false;
    private static Thread writerThread = null;

    private static final DateTimeFormatter TF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private record LogEntry(Level level, String line) {}

    public static void setMinimumLevel(Level level) { minimumLevel = level; }

    public static void enableFileLogging(String filePath) {
        try {
            File f = new File(filePath);
            f.getParentFile().mkdirs();
            fileWriter = new PrintWriter(new FileWriter(f, true), true);
            logFilePath = filePath; logToFile = true;
            if (!running) {
                running = true;
                writerThread = new Thread(LogService::writerLoop, "LogService-Writer");
                writerThread.setDaemon(false);
                writerThread.start();
            }
            info("[LogService] Логирование в файл включено: " + filePath);
        } catch (IOException e) {
            error("[LogService] Не удалось открыть файл логов: " + filePath, e);
        }
    }

    public static void disableFileLogging() {
        logToFile = false; running = false;
        try { if (writerThread != null) writerThread.join(200); } catch (InterruptedException ignored) {}
        if (fileWriter != null) { fileWriter.flush(); fileWriter.close(); fileWriter = null; }
    }

    public static String getLogFilePath() { return logFilePath; }

    public static void flushAndClose() {
        running = false;
        if (fileWriter != null) { fileWriter.flush(); }
    }

    public static void debug(String msg) { log(Level.DEBUG, msg, null); }
    public static void debug(String msg, Throwable t) { log(Level.DEBUG, msg, t); }
    public static void info(String msg) { log(Level.INFO, msg, null); }
    public static void info(String msg, Throwable t) { log(Level.INFO, msg, t); }
    public static void warn(String msg) { log(Level.WARN, msg, null); }
    public static void warn(String msg, Throwable t) { log(Level.WARN, msg, t); }
    public static void error(String msg) { log(Level.ERROR, msg, null); }
    public static void error(String msg, Throwable t) { log(Level.ERROR, msg, t); }

    public static String format(Level level, LocalDateTime time, String message) {
        if (level == null) level = Level.INFO;
        if (time == null) throw new IllegalArgumentException("time must not be null");
        if (message == null) message = "";
        String levelText = String.format("%-5s", level.name());
        String prefix = time.format(TF) + "  " + levelText + "  ";
        String[] lines = message.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        StringBuilder formatted = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) formatted.append('\n');
            formatted.append(prefix).append(lines[i]);
        }
        return formatted.toString();
    }

    private static void log(Level level, String msg, Throwable t) {
        if (level.ordinal() < minimumLevel.ordinal()) return;
        LocalDateTime now = LocalDateTime.now();
        String line = format(level, now, msg);
        PrintWriter console = level == Level.ERROR
                ? new PrintWriter(System.err, true)
                : new PrintWriter(System.out, true);
        console.println(line);
        String stackText = t == null ? "" : getStackTraceText(t);
        if (!stackText.isEmpty()) console.println(format(level, now, stackText));
        if (logToFile && fileWriter != null) {
            QUEUE.offer(new LogEntry(level, line));
            if (!stackText.isEmpty()) QUEUE.offer(new LogEntry(level, format(level, now, stackText)));
        }
    }

    static String getStackTraceText(Throwable throwable) {
        if (throwable == null) return "";
        StringWriter stack = new StringWriter();
        throwable.printStackTrace(new PrintWriter(stack));
        String text = stack.toString();
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == '\n' || text.charAt(end - 1) == '\r')) end--;
        return text.substring(0, end);
    }

    private static void writerLoop() {
        while (running || !QUEUE.isEmpty()) {
            try {
                LogEntry entry = QUEUE.poll();
                if (entry != null && fileWriter != null) {
                    fileWriter.println(entry.line());
                    if (entry.level() == Level.ERROR) fileWriter.flush();
                } else Thread.sleep(10);
            } catch (Exception e) {
                System.err.println(format(Level.ERROR, LocalDateTime.now(), "[LogService] Не удалось записать лог: " + e.getMessage()));
            }
        }
        while (!QUEUE.isEmpty()) {
            LogEntry entry = QUEUE.poll();
            if (entry != null && fileWriter != null) fileWriter.println(entry.line());
        }
        if (fileWriter != null) fileWriter.flush();
    }

    // --- UI viewer helper: попытаться открыть файл логов через Desktop, fallback — информировать об отсутствии ---
    public static void showLogViewer() {
        try {
            String path = getLogFilePath();
            if (path != null) {
                java.awt.Desktop.getDesktop().open(new java.io.File(path));
                return;
            }
        } catch (Throwable t) {
            info("[LogService] Просмотр логов через desktop недоступен: " + t.getMessage());
            return;
        }
        info("[LogService] Просмотр логов недоступен");
    }
}
