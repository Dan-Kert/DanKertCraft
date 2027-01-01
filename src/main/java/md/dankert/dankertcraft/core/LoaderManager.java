package md.dankert.dankertcraft.core;

import java.io.IOException;

public interface LoaderManager {
    LoaderType type();

    boolean isSupported(String mcVersion);

    VersionData prepare(String mcVersion, String requestedLoaderVersion, String instanceName,
                        InstallContext context) throws IOException;

    VersionData loadCachedProfile(String mcVersion, String loaderVersion) throws IOException;

    String resolveLoaderVersion(String mcVersion, String instanceName);
}
