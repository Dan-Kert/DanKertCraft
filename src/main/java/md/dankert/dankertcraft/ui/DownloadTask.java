package md.dankert.dankertcraft.ui;

import javafx.application.Platform;
import javafx.concurrent.Task;
import md.dankert.dankertcraft.core.ProgressListener;
import md.dankert.dankertcraft.core.ProgressInfo;
import md.dankert.dankertcraft.core.MinecraftInstaller;
import md.dankert.dankertcraft.core.InstallContext;
import md.dankert.dankertcraft.utils.LanguageStrings;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.Deque;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleObjectProperty;

public class DownloadTask extends Task<Void> implements ProgressListener {
    private final String url;
    private final File destination;
    private MinecraftInstaller installer; // Ссылка на installer для поддержки отмены
    private InstallContext installContext;

    private volatile boolean paused = false;

    private final ObjectProperty<ProgressInfo> progressInfo = new SimpleObjectProperty<>(
            new ProgressInfo(LanguageStrings.get("label.preparation"), 0, 0, 0, 0, 0, -1));
    private final Deque<long[]> speedSamples = new ArrayDeque<>();
    private volatile long lastUiPublishNanos;
    private volatile ProgressInfo latestInfo = progressInfo.get();
    private volatile long externallyExpectedBytes;

    public DownloadTask(String url, File destination) {
        this.url = url;
        this.destination = destination;
    }

    public void setInstaller(MinecraftInstaller installer) {
        this.installer = installer;
    }

    public void setInstallContext(InstallContext context) {
        this.installContext = context;
        if (context != null) context.setListener(this);
    }

    public ReadOnlyObjectProperty<ProgressInfo> progressInfoProperty() {
        return progressInfo;
    }

    @Override
    public void onExpectedBytes(long totalBytes) {
        long next = Math.max(0, totalBytes);
        long previous = externallyExpectedBytes;
        if (next > previous && installContext != null) installContext.addExpectedBytes(next - previous);
        externallyExpectedBytes = Math.max(previous, next);
    }

    // --- МЕТОДЫ ИНТЕРФЕЙСА ProgressListener ---
    @Override
    public void onProgress(String stage, int current, int total, long totalBytesSession) {
        ProgressInfo info = new ProgressInfo(stage, current, total, Math.max(0, totalBytesSession),
                installContext == null ? 0 : installContext.getTotalBytesExpected(), 0, -1);
        onProgress(info);
    }

    @Override
    public void onProgress(ProgressInfo rawInfo) {
        long now = System.nanoTime();
        long bytesDone = Math.max(rawInfo.bytesDone(), latestInfo.bytesDone());
        double speed = sampleSpeed(bytesDone, now);
        long eta = -1;
        if (now - startedNanos >= 2_000_000_000L && speed > 0 && rawInfo.bytesTotal() > bytesDone) {
            eta = Math.max(0, Math.round((rawInfo.bytesTotal() - bytesDone) / speed));
        }
        ProgressInfo info = new ProgressInfo(rawInfo.stage(), rawInfo.filesDone(), rawInfo.filesTotal(),
                bytesDone, rawInfo.bytesTotal(), speed, eta);
        latestInfo = info;
        if (info.bytesTotal() > 0) updateProgress(Math.min(info.bytesDone(), info.bytesTotal()), info.bytesTotal());
        else if (info.filesTotal() > 0) updateProgress(info.filesDone(), info.filesTotal());

        updateMessage(info.stage() + " | " + info.filesDone() + " / " + info.filesTotal());
        publishThrottled(info, now);
    }

    private final long startedNanos = System.nanoTime();

    private synchronized double sampleSpeed(long bytes, long now) {
        speedSamples.addLast(new long[]{now, bytes});
        long cutoff = now - 3_000_000_000L;
        while (speedSamples.size() > 1 && speedSamples.peekFirst()[0] < cutoff) speedSamples.removeFirst();
        if (speedSamples.size() < 2) return 0;
        long[] first = speedSamples.peekFirst();
        long[] last = speedSamples.peekLast();
        long elapsed = last[0] - first[0];
        return elapsed <= 0 || last[1] < first[1] ? 0 : (last[1] - first[1]) * 1_000_000_000.0 / elapsed;
    }

    private synchronized void publishThrottled(ProgressInfo info, long now) {
        boolean complete = info.bytesTotal() > 0 && info.bytesDone() >= info.bytesTotal()
                || info.filesTotal() > 0 && info.filesDone() >= info.filesTotal();
        if (now - lastUiPublishNanos < 200_000_000L && !complete) return;
        lastUiPublishNanos = now;
        Platform.runLater(() -> progressInfo.set(info));
    }

    // --- УПРАВЛЕНИЕ ПОТОКОМ ---
    public void pause() {
        this.paused = true;
        if (installer != null && installContext != null) {
            installer.setPaused(installContext, true);
        }
        ProgressInfo current = latestInfo;
        updateMessage(current.stage() + " | Пауза");
    }

    public void resume() { 
        this.paused = false;
        if (installer != null && installContext != null) {
            installer.setPaused(installContext, false);
        }
    }
    
    public boolean isPaused() { 
        return paused; 
    }

    public void cancelDownload() {
        // Останавливаем installer если он есть
        if (installer != null && installContext != null) {
            installer.cancel(installContext);
        }
    }

    @Override
    protected Void call() throws Exception {
        // Если это простая загрузка одного файла (через конструктор)
        if (url != null && !url.equals("dummy_url")) {
            runSingleDownload();
        }
        // Если это сложная установка (complexTask в InstallWindow),
        // код будет выполняться внутри переопределенного call().
        return null;
    }

    private void runSingleDownload() throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestProperty("User-Agent", "Mozilla/5.0");
        long fileSize = conn.getContentLengthLong();

        if (destination.getParentFile() != null) destination.getParentFile().mkdirs();

        try (InputStream in = conn.getInputStream();
             FileOutputStream out = new FileOutputStream(destination)) {

            byte[] buffer = new byte[8192];
            int read;
            long downloaded = 0;

            while ((read = in.read(buffer)) != -1) {
                if (isCancelled()) return;
                while (paused) {
                    if (isCancelled()) return;
                    Thread.sleep(100);
                }

                out.write(buffer, 0, read);
                downloaded += read;

                // Используем наш же метод для обновления UI
                onProgress(new ProgressInfo(LanguageStrings.get("label.downloading.file"), 0, 0,
                    downloaded, Math.max(0, fileSize), 0, -1));
            }
        }
    }
}