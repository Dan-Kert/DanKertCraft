package md.dankert.dankertcraft.core;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import md.dankert.dankertcraft.utils.NetworkService;

/** Mutable state owned by a single install or launch-preparation operation. */
public final class InstallContext implements NetworkService.CancellationToken {
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final AtomicBoolean paused = new AtomicBoolean();
    private final AtomicInteger errors = new AtomicInteger();
    private final AtomicInteger completedFiles = new AtomicInteger();
    private final AtomicInteger expectedFiles = new AtomicInteger();
    private final AtomicInteger consecutiveNetworkFailures = new AtomicInteger();
    private final AtomicBoolean networkOffline = new AtomicBoolean();
    private volatile ProgressListener listener;
    private final AtomicLong totalBytesDownloaded = new AtomicLong();
    private final AtomicLong totalBytesExpected = new AtomicLong();
    private volatile String progressStage = "";

    public InstallContext(ProgressListener listener) {
        this.listener = listener;
    }

    public void cancel() {
        cancelled.set(true);
    }

    @Override
    public boolean isCancelled() {
        return cancelled.get();
    }

    public void setPaused(boolean value) {
        paused.set(value);
    }

    public boolean isPaused() {
        return paused.get();
    }

    public ProgressListener getListener() {
        return listener;
    }

    public void setListener(ProgressListener value) {
        listener = value;
    }

    public long getTotalBytesDownloaded() {
        return totalBytesDownloaded.get();
    }

    @Override
    public void addDownloadedBytes(long bytes) {
        totalBytesDownloaded.addAndGet(Math.max(0, bytes));
        notifyProgress();
    }

    public long getTotalBytesExpected() {
        return totalBytesExpected.get();
    }

    public void addExpectedBytes(long bytes) {
        totalBytesExpected.addAndGet(Math.max(0, bytes));
    }

    public void setExpectedBytes(long bytes) {
        totalBytesExpected.set(Math.max(0, bytes));
    }

    public void publishProgress(String stage, int current, int total) {
        progressStage = stage == null ? "" : stage;
        completedFiles.set(Math.max(0, current));
        expectedFiles.set(Math.max(0, total));
        notifyProgress();
    }

    private void notifyProgress() {
        ProgressListener currentListener = listener;
        if (currentListener != null) {
            currentListener.onProgress(new ProgressInfo(progressStage, completedFiles.get(), expectedFiles.get(),
                    totalBytesDownloaded.get(), totalBytesExpected.get(), 0, -1));
        }
    }

    public AtomicInteger getErrors() {
        return errors;
    }

    public AtomicInteger getCompletedFiles() {
        return completedFiles;
    }

    public AtomicInteger getConsecutiveNetworkFailures() {
        return consecutiveNetworkFailures;
    }

    public AtomicBoolean getNetworkOffline() {
        return networkOffline;
    }
}
