package md.dankert.dankertcraft.core;

/** Immutable progress snapshot shared by installers and the download UI. */
public record ProgressInfo(
        String stage,
        int filesDone,
        int filesTotal,
        long bytesDone,
        long bytesTotal,
        double speedBytesPerSec,
        long etaSeconds) {
}