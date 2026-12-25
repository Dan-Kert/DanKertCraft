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
    private final AtomicInteger consecutiveNetworkFailures = new AtomicInteger();
    private final AtomicBoolean networkOffline = new AtomicBoolean();
    private volatile ProgressListener listener;
    private final AtomicLong totalBytesDownloaded = new AtomicLong();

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

    public void addDownloadedBytes(long bytes) {
        totalBytesDownloaded.addAndGet(Math.max(0, bytes));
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
