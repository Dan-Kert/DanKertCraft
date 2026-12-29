package md.dankert.dankertcraft.core;

public interface ProgressListener {
    void onProgress(String stage, int current, int total, long bytesDownloaded);

    default void onProgress(ProgressInfo progressInfo) {
        onProgress(progressInfo.stage(), progressInfo.filesDone(), progressInfo.filesTotal(), progressInfo.bytesDone());
    }

    default void onExpectedBytes(long totalBytes) { }
}