package md.dankert.dankertcraft.core;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import md.dankert.dankertcraft.utils.InstanceConfigHelper;
import md.dankert.dankertcraft.utils.LanguageStrings;
import md.dankert.dankertcraft.utils.LogService;
import md.dankert.dankertcraft.utils.NetworkService;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

/** Common safe install pipeline for loaders distributed as installer JARs. */
public abstract class InstallerLoaderManager implements LoaderManager {
    protected static final long INSTALLER_TIMEOUT_MINUTES = 5;
    private static final Gson GSON = new Gson();
    private static final Pattern SHA1 = Pattern.compile("(?i)^[0-9a-f]{40}$");
    private static final ConcurrentHashMap<String, ReentrantLock> INSTALL_LOCKS = new ConcurrentHashMap<>();
    protected final String workDir;

    protected InstallerLoaderManager(String workDir) { this.workDir = workDir; }

    protected abstract String installerHost();
    protected abstract String installerUrl(String loaderVersion);
    protected abstract String installerSha1Url(String loaderVersion);
    protected abstract String installerFileName(String loaderVersion);
    protected abstract String profileIdPrefix();

    protected boolean matchesProfileId(String id) {
        String prefix = profileIdPrefix();
        if (prefix == null || prefix.isEmpty()) return id != null;
        return prefix.startsWith("-") ? id != null && id.contains(prefix)
                : id != null && id.startsWith(prefix);
    }

    protected File downloadInstaller(String loaderVersion, InstallContext context) throws IOException {
        InstallContext operation = operation(context);
        String artifactUrl = installerUrl(loaderVersion);
        String checksumUrl = installerSha1Url(loaderVersion);
        requireAllowedUrl(artifactUrl, installerHost());
        requireAllowedUrl(checksumUrl, installerHost());
        String[] checksumFields = NetworkService.downloadToStringOnHost(checksumUrl, operation, installerHost())
                .trim().split("\\s+");
        if (checksumFields.length == 0 || !SHA1.matcher(checksumFields[0]).matches()) {
            throw new IOException(text("loader.installer.checksum.invalid", loaderName()));
        }
        String checksum = checksumFields[0];
        File destination = new File(workDir, "loaders" + File.separator + installerFileName(loaderVersion));
        Files.createDirectories(destination.toPath().getParent());
        if (destination.isFile() && checksum.equalsIgnoreCase(NetworkService.calculateSHA1(destination))) return destination;
        Files.deleteIfExists(destination.toPath());
        NetworkService.ProgressListener progress = operation.getListener() == null ? null
                : (downloaded, total) -> operation.getListener().onProgress(
                        LanguageStrings.get("label.downloading") + " " + loaderName(), 0, 1, downloaded);
        try {
            NetworkService.downloadFileOnHost(artifactUrl, destination.getAbsolutePath(), checksum,
                    "SHA-1", progress, operation, installerHost());
        } catch (IOException mismatchOrDownloadError) {
            Files.deleteIfExists(destination.toPath());
            throw mismatchOrDownloadError;
        }
        return destination;
    }

    protected void ensureVanillaFiles(String mcVersion, String instanceName, InstallContext context) throws IOException {
        File versionDirectory = new File(workDir, "versions" + File.separator + mcVersion);
        File vanillaJson = new File(versionDirectory, mcVersion + ".json");
        File vanillaJar = new File(versionDirectory, mcVersion + ".jar");
        if (!vanillaJson.isFile() || !vanillaJar.isFile()) {
            MinecraftInstaller.getInstance(workDir).install(mcVersion, MinecraftInstaller.InstallType.VANILLA,
                    "Auto", operation(context).getListener(), instanceName, operation(context));
        }
        if (!vanillaJson.isFile() || !vanillaJar.isFile()) {
            throw new IOException(text("loader.installer.vanilla.missing", loaderName(), mcVersion));
        }
    }

    protected String ensureJava(String mcVersion, InstallContext context) throws IOException {
        return MinecraftInstaller.getInstance(workDir).ensureJavaForMinecraft(mcVersion,
                operation(context).getListener(), operation(context));
    }

    protected InstallLock acquireInstallLock(InstallContext context) throws IOException {
        String key = new File(workDir).getCanonicalPath();
        ReentrantLock lock = INSTALL_LOCKS.computeIfAbsent(key, ignored -> new ReentrantLock());
        InstallContext operation = operation(context);
        FileChannel channel = null;
        try {
            while (!lock.tryLock(200, TimeUnit.MILLISECONDS)) {
                if (operation.isCancelled()) throw new CancellationException(text("loader.installer.cancelled", loaderName()));
            }
            File lockFile = new File(new File(workDir, ".locks"), "loader-install.lock");
            Files.createDirectories(lockFile.toPath().getParent());
            channel = FileChannel.open(lockFile.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            while (true) {
                if (operation.isCancelled()) throw new CancellationException(text("loader.installer.cancelled", loaderName()));
                try {
                    FileLock fileLock = channel.tryLock();
                    if (fileLock != null) return new InstallLock(lock, channel, fileLock);
                } catch (OverlappingFileLockException anotherOperationInProcess) {
                    // The canonical-path ReentrantLock handles same-process operations; keep polling defensively.
                }
                Thread.sleep(200);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            closeQuietly(channel);
            if (lock.isHeldByCurrentThread()) lock.unlock();
            throw new CancellationException(text("loader.installer.cancelled", loaderName()));
        } catch (IOException | RuntimeException failure) {
            closeQuietly(channel);
            if (lock.isHeldByCurrentThread()) lock.unlock();
            throw failure;
        }
    }

    private static void closeQuietly(FileChannel channel) {
        if (channel == null) return;
        try { channel.close(); } catch (IOException ignored) { }
    }

    protected static final class InstallLock implements AutoCloseable {
        private final ReentrantLock processLock;
        private final FileChannel channel;
        private final FileLock fileLock;

        private InstallLock(ReentrantLock processLock, FileChannel channel, FileLock fileLock) {
            this.processLock = processLock;
            this.channel = channel;
            this.fileLock = fileLock;
        }

        @Override public void close() {
            try { fileLock.release(); } catch (IOException ignored) { }
            closeQuietly(channel);
            processLock.unlock();
        }
    }

    @FunctionalInterface
    protected interface InstallerAction<T> {
        T run() throws IOException;
    }

    protected <T> T withGeneratedProfileRollback(File generated, InstallerAction<T> action) throws IOException {
        byte[] previous = generated.isFile() ? Files.readAllBytes(generated.toPath()) : null;
        try {
            return action.run();
        } catch (IOException | RuntimeException failure) {
            try {
                if (previous == null) {
                    Files.deleteIfExists(generated.toPath());
                    File parent = generated.getParentFile();
                    if (parent != null) Files.deleteIfExists(parent.toPath());
                } else {
                    Files.createDirectories(generated.toPath().getParent());
                    Files.write(generated.toPath(), previous);
                }
            } catch (IOException cleanupError) {
                failure.addSuppressed(cleanupError);
                LogService.warn("[" + loaderName() + "] Could not restore generated installer profile: " + cleanupError.getMessage());
            }
            throw failure;
        }
    }

    protected void installClient(File installerJar, String javaExecutable, File installDirectory,
                                 InstallContext context) throws IOException {
        InstallContext operation = operation(context);
        if (operation.isCancelled()) throw new CancellationException(text("loader.installer.cancelled", loaderName()));
        File launcherProfiles = new File(installDirectory, "launcher_profiles.json");
        boolean launcherProfilesExisted = launcherProfiles.exists();
        ensureLauncherProfiles(installDirectory);
        File logFile = new File(workDir, "logs" + File.separator + loaderFileStem() + "-installer.log");
        File parent = logFile.getParentFile();
        if (parent != null) Files.createDirectories(parent.toPath());
        ProcessBuilder builder = new ProcessBuilder(javaExecutable, "-jar", installerJar.getAbsolutePath(),
                "--installClient", installDirectory.getAbsolutePath());
        builder.directory(new File(workDir));
        builder.redirectErrorStream(true);
        LogService.info("[" + loaderName() + " installer] " + text("loader.installer.start", loaderName()));
        Process process;
        try {
            process = builder.start();
        } catch (IOException startFailure) {
            cleanupSyntheticLauncherProfiles(launcherProfiles, launcherProfilesExisted);
            throw startFailure;
        }
        Deque<String> tail = new ArrayDeque<>();
        IOException[] readFailure = new IOException[1];
        Thread reader = new Thread(() -> readInstallerOutput(process, logFile, tail, readFailure),
                loaderFileStem() + "-installer-output");
        reader.setDaemon(true);
        reader.start();
        boolean timedOut = false;
        boolean cancelled = false;
        try {
            long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(INSTALLER_TIMEOUT_MINUTES);
            while (true) {
                if (operation.isCancelled()) {
                    cancelled = true;
                    process.destroyForcibly();
                    break;
                }
                if (process.waitFor(250, TimeUnit.MILLISECONDS)) break;
                if (System.nanoTime() >= deadline) {
                    timedOut = true;
                    process.destroyForcibly();
                    break;
                }
            }
            if (process.isAlive()) process.waitFor();
            reader.join();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            try { reader.join(); } catch (InterruptedException again) { Thread.currentThread().interrupt(); }
            cleanupSyntheticLauncherProfiles(launcherProfiles, launcherProfilesExisted);
            throw new CancellationException(text("loader.installer.cancelled", loaderName()));
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
        String fullTail = String.join(System.lineSeparator(), tail);
        if (readFailure[0] != null) LogService.error("[" + loaderName() + " installer] "
                + text("loader.installer.log.read.error", loaderName()), readFailure[0]);
        if (cancelled) {
            LogService.warn("[" + loaderName() + " installer] " + text("loader.installer.cancelled", loaderName()));
            cleanupSyntheticLauncherProfiles(launcherProfiles, launcherProfilesExisted);
            throw new CancellationException(text("loader.installer.cancelled", loaderName()));
        }
        if (timedOut) {
            LogService.error("[" + loaderName() + " installer] " + fullTail);
            cleanupSyntheticLauncherProfiles(launcherProfiles, launcherProfilesExisted);
            throw new IOException(text("loader.installer.timeout", loaderName(), INSTALLER_TIMEOUT_MINUTES));
        }
        if (process.exitValue() != 0) {
            String message = formatInstallerFailure(loaderName(), process.exitValue(), lastNonEmptyLine(tail));
            LogService.error("[" + loaderName() + " installer] " + fullTail);
            cleanupSyntheticLauncherProfiles(launcherProfiles, launcherProfilesExisted);
            throw new IOException(message);
        }
    }

    private void cleanupSyntheticLauncherProfiles(File file, boolean existedBefore) {
        if (existedBefore || !file.isFile()) return;
        try {
            if ("{\"profiles\":{}}".equals(Files.readString(file.toPath(), StandardCharsets.UTF_8))) {
                Files.deleteIfExists(file.toPath());
            }
        } catch (IOException cleanupError) {
            LogService.warn("[" + loaderName() + "] Could not remove synthetic launcher_profiles.json: " + cleanupError.getMessage());
        }
    }

    protected InstallerProfile readInstallerProfile(File installerJar) throws IOException {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(installerJar)) {
            java.util.zip.ZipEntry entry = zip.getEntry("install_profile.json");
            if (entry == null) throw new IOException(text("loader.installer.profile.missing", loaderName()));
            try (java.io.InputStream input = zip.getInputStream(entry);
                 InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
                JsonObject profile = JsonParser.parseReader(reader).getAsJsonObject();
                String id = profile.has("version") && profile.get("version").isJsonPrimitive()
                        ? profile.get("version").getAsString() : null;
                String minecraft = profile.has("minecraft") && profile.get("minecraft").isJsonPrimitive()
                        ? profile.get("minecraft").getAsString() : null;
                boolean idMatches = matchesProfileId(id);
                if (id == null || minecraft == null || !idMatches) {
                    throw new IOException(text("loader.installer.profile.invalid", loaderName()));
                }
                return new InstallerProfile(id, minecraft);
            }
        } catch (RuntimeException malformed) {
            throw new IOException(text("loader.installer.profile.invalid", loaderName()), malformed);
        }
    }

    protected VersionData readGeneratedProfile(File profileFile, String mcVersion, String expectedId) throws IOException {
        if (!profileFile.isFile()) return null;
        try {
            VersionData profile = GSON.fromJson(Files.readString(profileFile.toPath(), StandardCharsets.UTF_8), VersionData.class);
            if (profile == null || !expectedId.equals(profile.id) || !mcVersion.equals(profile.inheritsFrom)
                    || profile.mainClass == null || profile.mainClass.isBlank() || profile.libraries == null) return null;
            return profile;
        } catch (Exception malformed) {
            LogService.warn("[" + loaderName() + "] " + text("loader.profile.invalid", loaderName(), profileFile.getName()));
            return null;
        }
    }

    protected void validateUrlLessArtifacts(VersionData profile) throws IOException {
        if (profile.libraries == null) return;
        for (VersionData.Library library : profile.libraries) {
            if (library.downloads != null && library.downloads.artifact != null) {
                requireInstallerArtifactIfUrlMissing(library.downloads.artifact);
            }
            VersionData.Artifact nativeArtifact = MinecraftInstaller.selectNativeArtifact(library, osFamily());
            if (nativeArtifact != null) requireInstallerArtifactIfUrlMissing(nativeArtifact);
        }
    }

    protected boolean areLibrariesAvailable(VersionData profile) {
        if (profile.libraries == null) return false;
        MinecraftInstaller installer = MinecraftInstaller.getInstance(workDir);
        for (VersionData.Library library : profile.libraries) {
            if (!installer.isLibraryAllowed(library)) continue;
            String path = installer.getLibraryClasspathPath(library);
            if (path != null && !new File(workDir, "libraries" + File.separator + path).isFile()) return false;
            VersionData.Artifact artifact = library.downloads == null ? null : library.downloads.artifact;
            if (artifact != null && !isArtifactAvailable(artifact)) return false;
            VersionData.Artifact nativeArtifact = MinecraftInstaller.selectNativeArtifact(library, osFamily());
            if (nativeArtifact != null && !isArtifactAvailable(nativeArtifact)) return false;
        }
        return true;
    }

    private boolean isArtifactAvailable(VersionData.Artifact artifact) {
        if (artifact.path == null || artifact.path.isBlank()) return false;
        File file = new File(workDir, "libraries" + File.separator + artifact.path);
        if (!file.isFile()) return false;
        if (artifact.sha1 == null || artifact.sha1.isBlank()) return true;
        try {
            return NetworkService.calculateSHA1(file).equalsIgnoreCase(artifact.sha1);
        } catch (IOException ignored) {
            return false;
        }
    }

    protected VersionData downloadAndValidateLibraries(VersionData profile, InstallContext context) throws IOException {
        validateUrlLessArtifacts(profile);
        InstallContext install = operation(context);
        MinecraftInstaller.getInstance(workDir).downloadLibraries(profile, install);
        if (install.isCancelled()) throw new CancellationException(text("loader.installer.cancelled", loaderName()));
        if (!areLibrariesAvailable(profile)) {
            throw new IOException(text("loader.libraries.missing", loaderName()));
        }
        return profile;
    }

    protected void writeCachedProfile(File source, File cache) throws IOException {
        writeJsonAtomically(cache, Files.readString(source.toPath(), StandardCharsets.UTF_8));
    }

    protected File generatedProfileFile(String profileId) {
        return new File(workDir, "versions" + File.separator + profileId + File.separator + profileId + ".json");
    }

    protected static String formatInstallerFailure(String displayName, int exitCode, String lastLine) {
        String detail = lastLine == null || lastLine.isBlank() ? LanguageStrings.get("loader.installer.no.details") : lastLine;
        return text("loader.installer.failure", displayName, exitCode, detail);
    }

    static String formatInstallerFailureMessage(String displayName, int exitCode, String lastLine, String language) {
        String detail = lastLine == null || lastLine.isBlank()
                ? LanguageStrings.get("loader.installer.no.details", language) : lastLine;
        return String.format(java.util.Locale.ROOT,
                LanguageStrings.get("loader.installer.failure", language), displayName, exitCode, detail);
    }

    static void ensureLauncherProfilesForTest(File installDirectory) throws IOException {
        ensureLauncherProfiles(installDirectory);
    }

    protected static final class InstallerProfile {
        public final String versionId;
        public final String minecraftVersion;
        InstallerProfile(String versionId, String minecraftVersion) {
            this.versionId = versionId;
            this.minecraftVersion = minecraftVersion;
        }
    }

    protected abstract String loaderName();

    protected String loaderFileStem() { return loaderName().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", ""); }

    private static String text(String key, Object... values) {
        return String.format(java.util.Locale.ROOT, LanguageStrings.get(key), values);
    }

    static void ensureLauncherProfiles(File installDirectory) throws IOException {
        Files.createDirectories(installDirectory.toPath());
        File target = new File(installDirectory, "launcher_profiles.json");
        if (target.exists()) return;
        File temporary = File.createTempFile("launcher_profiles-", ".tmp", installDirectory);
        try {
            Files.writeString(temporary.toPath(), "{\"profiles\":{}}", StandardCharsets.UTF_8);
            try {
                Files.createLink(target.toPath(), temporary.toPath());
            } catch (java.nio.file.FileAlreadyExistsException exists) {
                // Another installer operation created the file first; do not overwrite it.
            } catch (UnsupportedOperationException | IOException linkUnsupported) {
                try { Files.move(temporary.toPath(), target.toPath()); }
                catch (java.nio.file.FileAlreadyExistsException exists) { /* Existing file wins. */ }
            }
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    private void readInstallerOutput(Process process, File logFile, Deque<String> tail, IOException[] failure) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
             java.io.BufferedWriter writer = Files.newBufferedWriter(logFile.toPath(), StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                String tagged = "[" + loaderName() + " installer] " + line;
                LogService.info(tagged);
                writer.write(tagged);
                writer.newLine();
                writer.flush();
                synchronized (tail) {
                    if (tail.size() == 30) tail.removeFirst();
                    tail.addLast(line);
                }
            }
        } catch (IOException error) { failure[0] = error; }
    }

    private String lastNonEmptyLine(Deque<String> tail) {
        synchronized (tail) {
            var iterator = tail.descendingIterator();
            while (iterator.hasNext()) {
                String line = iterator.next().trim();
                if (!line.isEmpty()) return line;
            }
        }
        return "";
    }

    private void requireInstallerArtifactIfUrlMissing(VersionData.Artifact artifact) throws IOException {
        if (artifact.url != null && !artifact.url.isBlank()) return;
        if (artifact.path == null || artifact.path.isBlank()) {
            throw new IOException(text("loader.url-less.no-path", loaderName()));
        }
        File file = new File(workDir, "libraries" + File.separator + artifact.path);
        if (!file.isFile()) throw new IOException(text("loader.url-less.missing", loaderName(), artifact.path));
        if (artifact.sha1 != null && !artifact.sha1.isBlank()
                && !NetworkService.calculateSHA1(file).equalsIgnoreCase(artifact.sha1)) {
            Files.deleteIfExists(file.toPath());
            throw new IOException(text("loader.url-less.bad-sha1", loaderName(), artifact.path));
        }
    }

    private InstallContext operation(InstallContext context) {
        return context == null ? MinecraftInstaller.getInstance(workDir).newContext(null) : context;
    }

    private String osFamily() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("win")) return "windows";
        if (os.contains("mac")) return "osx";
        return "linux";
    }

    private static void requireAllowedUrl(String value, String host) throws IOException {
        try {
            java.net.URI uri = new java.net.URI(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || !host.equalsIgnoreCase(uri.getHost())
                    || uri.getUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)) {
                throw new IOException(text("loader.url.rejected", host));
            }
        } catch (java.net.URISyntaxException invalid) {
            throw new IOException(text("loader.url.rejected", host), invalid);
        }
    }

    protected String readSavedLoaderVersion(String instanceName) {
        if (instanceName == null || instanceName.isBlank()) return null;
        File file = new File(workDir, "instances" + File.separator + instanceName + File.separator + "instance.json");
        if (!file.isFile()) return null;
        try {
            JsonObject config = JsonParser.parseString(Files.readString(file.toPath(), StandardCharsets.UTF_8)).getAsJsonObject();
            return InstanceConfigHelper.getLoaderVersion(config, type());
        } catch (Exception error) {
            LogService.warn("[" + loaderName() + "] " + message("loader.config.read", error.getMessage()));
            return null;
        }
    }

    protected void saveLoaderVersion(String instanceName, String version) {
        if (instanceName == null || instanceName.isBlank() || version == null) return;
        File file = new File(workDir, "instances" + File.separator + instanceName + File.separator + "instance.json");
        if (!file.isFile()) return;
        try {
            JsonObject config = JsonParser.parseString(Files.readString(file.toPath(), StandardCharsets.UTF_8)).getAsJsonObject();
            InstanceConfigHelper.setLoaderVersion(config, type(), version);
            writeJsonAtomically(file, GSON.toJson(config));
        } catch (Exception error) {
            LogService.warn("[" + loaderName() + "] " + message("loader.config.write", error.getMessage()));
        }
    }

    protected void writeJsonAtomically(File target, String json) throws IOException {
        Files.createDirectories(target.toPath().getParent());
        File temporary = File.createTempFile(target.getName() + "-", ".tmp", target.getParentFile());
        try {
            Files.writeString(temporary.toPath(), json, StandardCharsets.UTF_8);
            try {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    protected String message(String key, Object... values) {
        return String.format(java.util.Locale.ROOT, LanguageStrings.get(key), values);
    }
}
