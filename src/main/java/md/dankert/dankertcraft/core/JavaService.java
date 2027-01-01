package md.dankert.dankertcraft.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import md.dankert.dankertcraft.utils.SystemContext;
import md.dankert.dankertcraft.utils.LanguageStrings;
import md.dankert.dankertcraft.utils.LogService;
import md.dankert.dankertcraft.utils.NetworkService;

import java.io.File;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.ArrayList;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipEntry;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * JavaService — объединяет JavaRuntimeManager, CrossPlatformJavaInstaller и FallbackJavaResolver.
 * Публичный API: resolveJavaRuntime(minecraftVersion) возвращает путь к java бинарнику.
 */
public class JavaService {
    private static final ConcurrentHashMap<Integer, ReentrantLock> INSTALL_LOCKS = new ConcurrentHashMap<>();
    private final String workDir;

    public JavaService(String workDir) {
        this.workDir = workDir;
    }

    public String resolveJavaRuntime(String minecraftVersion, ProgressListener listener) throws IOException {
        int required = determineRequiredJavaVersion(minecraftVersion);
        LogService.info("[JavaService] Требуется Java " + required + " для Minecraft " + minecraftVersion);
        return installJavaRuntime(required);
    }

    public int determineRequiredJavaVersion(String minecraftVersion) {
        if (minecraftVersion == null) return 17;
        try {
            String clean = minecraftVersion.replaceAll("[^0-9.]", "");
            String[] parts = clean.split("\\.");
            if (parts.length >= 1) {
                int major = Integer.parseInt(parts[0]);
                if (major >= 26) return 25;
            }
            if (parts.length >= 2) {
                int minor = Integer.parseInt(parts[1]);
                if ("1".equals(parts[0])) {
                    int patch = parts.length >= 3 ? Integer.parseInt(parts[2]) : 0;
                    if (minor > 20 || (minor == 20 && patch >= 5)) return 21;
                    if (minor == 20 || minor == 19 || minor == 18) return 17;
                    if (minor == 17) return 16;
                    if (minor >= 12) return 8;
                }
            }
        } catch (Exception ignored) {}
        return 8;
    }

    public int determineRequiredJavaVersionForLoader(String minecraftVersion, LoaderType loader) {
        if (loader == LoaderType.FORGE) {
            if (minecraftVersion == null) return 17;
            if (minecraftVersion.matches("^1\\.(13|14|15|16)(\\.[0-9]+)?$")) return 8;
            if (minecraftVersion.matches("^1\\.17(\\.[0-9]+)?$")) return 16;
                if (minecraftVersion.matches("^1\\.(18|19)(\\.[0-9]+)?$")) return 17;
                if (minecraftVersion.matches("^1\\.20(\\.[0-4])?$")) return 17;
                if (minecraftVersion.matches("^1\\.20\\.[5-9][0-9]*$")
                    || minecraftVersion.matches("^1\\.(2[1-9]|[3-9][0-9])(\\.[0-9]+)?$")) return 21;
        }
        return determineRequiredJavaVersion(minecraftVersion);
    }

    public String installJavaRuntime(int version) throws IOException {
        return installJavaRuntime(version, null, null);
    }

    public String installJavaRuntime(int version, ProgressListener listener, InstallContext context) throws IOException {
        ReentrantLock lock = INSTALL_LOCKS.computeIfAbsent(version, ignored -> new ReentrantLock());
        try {
            lock.lockInterruptibly();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Установка Java прервана", interrupted);
        }
        try {
            File runtimeDir = new File(workDir, "runtime");
            Files.createDirectories(runtimeDir.toPath());
            File targetDir = new File(runtimeDir, "java" + version);
            File javaBin = new File(new File(targetDir, "bin"), SystemContext.getJavaExecutableName());
            File marker = new File(targetDir, ".installed-ok");

            if (javaBin.isFile() && javaBin.canExecute()) {
                try {
                    verifyJava(javaBin, version);
                    if (!marker.isFile()) {
                        Files.write(marker.toPath(), new byte[0]);
                        LogService.info("[JavaService] Восстановлен маркер установленной Java " + version);
                    } else {
                        LogService.info("[JavaService] Java " + version + " уже установлена: " + javaBin.getAbsolutePath());
                    }
                    return javaBin.getAbsolutePath();
                } catch (IOException invalid) {
                    Files.deleteIfExists(marker.toPath());
                    LogService.warn("[JavaService] Java " + version + " не прошла проверку: " + invalid.getMessage());
                }
            }

            installJavaLocked(version, targetDir, listener, context);
            if (!javaBin.isFile() || !javaBin.canExecute()) {
                throw new IOException("Не найден исполняемый Java-бинарник в " + javaBin.getAbsolutePath());
            }
            if (!new File(targetDir, ".installed-ok").isFile()) {
                throw new IOException("Маркер установки Java " + version + " не создан");
            }
            return javaBin.getAbsolutePath();
        } finally {
            lock.unlock();
        }
    }

    private void installJavaLocked(int version, File targetDir, ProgressListener listener,
                                   InstallContext context) throws IOException {
        File runtimeDir = targetDir.getParentFile();
        File tempDir = new File(runtimeDir, ".tmp-java" + version);
        List<String> sourceErrors = new ArrayList<>();
        try {
            cleanupTempArtifacts(runtimeDir);
            checkInstallCancelled();
            List<JavaArchiveSource> sources = getJavaArchiveSources(version, sourceErrors);
            for (JavaArchiveSource source : sources) {
                File tmpFile = new File(runtimeDir, "java_temp" + version + source.extension);
                try {
                    checkInstallCancelled();
                    Files.deleteIfExists(tmpFile.toPath());
                    SystemContext.deleteDirectory(tempDir);
                    if (tempDir.exists()) throw new IOException("Не удалось очистить " + tempDir.getAbsolutePath());
                    Files.createDirectories(tempDir.toPath());
                    LogService.info("[JavaService] Скачивание Java " + version + " из " + source.name);
                    if (context != null) context.publishProgress(LanguageStrings.get("progress.java.download"), 0, 0);
                    final boolean[] expectedSizeReported = {false};
                    NetworkService.downloadFile(source.downloadUrl, tmpFile.getAbsolutePath(),
                            source.sha256, "SHA-256", (downloaded, total) -> {
                        if (total > 0 && !expectedSizeReported[0]) {
                            if (context != null) context.addExpectedBytes(total);
                            else if (listener != null) listener.onExpectedBytes(total);
                            expectedSizeReported[0] = true;
                        }
                        if (listener != null && context == null && total > 0) {
                            int pct = (int) ((downloaded * 100) / total);
                            listener.onProgress(LanguageStrings.get("progress.java.download") + " " + version + "... " + pct + "%", pct, 100, downloaded);
                        }
                    }, context);
                    checkInstallCancelled();

                    if (source.extension.equals(".zip")) {
                        safeUnzip(tmpFile, tempDir);
                    } else {
                        safeUntarGz(tmpFile, tempDir);
                    }
                    checkInstallCancelled();
                    stripSingleTopLevelFolder(tempDir);
                    makeJavaExecutable(tempDir);

                    File javaBin = new File(new File(tempDir, "bin"), SystemContext.getJavaExecutableName());
                    verifyJava(javaBin, version);
                    checkInstallCancelled();

                    SystemContext.deleteDirectory(targetDir);
                    if (targetDir.exists()) throw new IOException("Не удалось заменить старую Java " + targetDir.getAbsolutePath());
                    moveDirectoryWithRetry(tempDir, targetDir);
                    Files.write(new File(targetDir, ".installed-ok").toPath(), new byte[0]);
                    LogService.info("[JavaService] Java " + version + " установлена из " + source.name);
                    return;
                } catch (IOException | RuntimeException sourceError) {
                    String message = source.name + ": " + oneLine(sourceError.getMessage());
                    sourceErrors.add(message);
                    LogService.warn("[JavaService] Источник Java " + version + " не сработал: " + message);
                    Files.deleteIfExists(tmpFile.toPath());
                    SystemContext.deleteDirectory(tempDir);
                    if (Thread.currentThread().isInterrupted()) {
                        throw new IOException("Установка Java отменена", sourceError);
                    }
                }
            }
            throw new IOException("Не удалось скачать Java " + version + ": "
                    + (sourceErrors.isEmpty() ? "не найдено источников с контрольной суммой"
                    : String.join("; ", sourceErrors)));
        } catch (IOException | RuntimeException error) {
            if (Thread.currentThread().isInterrupted()) {
                throw new IOException("Установка Java отменена", error);
            }
            throw error instanceof IOException ? (IOException) error
                    : new IOException("Ошибка установки Java " + version + ": " + error.getMessage(), error);
        } finally {
            cleanupTempArtifacts(runtimeDir);
        }
    }

    private void cleanupTempArtifacts(File runtimeDir) throws IOException {
        File[] files = runtimeDir.listFiles();
        if (files == null) return;
        for (File file : files) {
            String name = file.getName();
            if (name.startsWith(".tmp-java")) {
                SystemContext.deleteDirectory(file);
                if (file.exists()) throw new IOException("Не удалось удалить временный каталог " + file.getAbsolutePath());
            } else if (name.startsWith("java_temp")) {
                if (file.isDirectory()) SystemContext.deleteDirectory(file);
                else Files.deleteIfExists(file.toPath());
                if (file.exists()) throw new IOException("Не удалось удалить временный файл " + file.getAbsolutePath());
            }
        }
    }

    private void checkInstallCancelled() throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new IOException("Установка Java отменена");
    }

    private static String oneLine(String message) {
        return message == null ? "неизвестная ошибка" : message.replaceAll("[\\r\\n]+", " ").trim();
    }

    private static final class JavaArchiveSource {
        private final String name;
        private final String downloadUrl;
        private final String sha256;
        private final String extension;

        private JavaArchiveSource(String name, String downloadUrl, String sha256, String extension) {
            this.name = name;
            this.downloadUrl = downloadUrl;
            this.sha256 = sha256;
            this.extension = extension;
        }
    }

    private List<JavaArchiveSource> getJavaArchiveSources(int version, List<String> errors) {
        List<JavaArchiveSource> sources = new ArrayList<>();
        try {
            sources.addAll(getAzulSources(version));
        } catch (Exception e) {
            errors.add("Azul Zulu: " + oneLine(e.getMessage()));
        }
        if (version == 11 || version == 17 || version >= 21) {
            try {
                sources.add(getMicrosoftSource(version));
            } catch (Exception e) {
                errors.add("Microsoft OpenJDK: " + oneLine(e.getMessage()));
            }
        }
        try {
            sources.addAll(getTemurinSources(version));
        } catch (Exception e) {
            errors.add("Adoptium/Temurin: " + oneLine(e.getMessage()));
        }
        return sources;
    }

    private List<JavaArchiveSource> getAzulSources(int version) throws IOException {
        String os = SystemContext.isWindows() ? "windows" : SystemContext.isMac() ? "macos" : "linux";
        String arch = SystemContext.isARM64() ? "aarch64" : "x64";
        String extension = SystemContext.isWindows() ? ".zip" : ".tar.gz";
        String archiveType = SystemContext.isWindows() ? "zip" : "tar.gz";
        String url = "https://api.azul.com/metadata/v1/zulu/packages/?java_version=" + version
                + "&os=" + os + "&arch=" + arch + "&archive_type=" + archiveType
                + "&java_package_type=jre&latest=true&release_status=ga&availability_types=CA"
                + "&page=1&page_size=50&include_fields=sha256_hash";
        JsonArray packages = JsonParser.parseString(NetworkService.downloadToString(url)).getAsJsonArray();
        List<JavaArchiveSource> sources = new ArrayList<>();
        for (int i = 0; i < packages.size(); i++) {
            JsonObject item = packages.get(i).getAsJsonObject();
            String name = getJsonString(item, "name");
            String downloadUrl = getJsonString(item, "download_url");
            String sha256 = getJsonString(item, "sha256_hash");
            if (name == null || downloadUrl == null || sha256 == null
                    || !sha256.matches("(?i)[0-9a-f]{64}")
                    || name.contains("-crac-") || name.contains("_musl_") || name.contains("-fx-")) {
                continue;
            }
            sources.add(new JavaArchiveSource("Azul Zulu " + name, downloadUrl, sha256, extension));
        }
        if (sources.isEmpty()) throw new IOException("метаданные не содержат подходящий пакет JRE с SHA-256");
        return sources;
    }

    private JavaArchiveSource getMicrosoftSource(int version) throws IOException {
        String os = SystemContext.isWindows() ? "windows" : SystemContext.isMac() ? "macos" : "linux";
        String arch = SystemContext.isARM64() ? "aarch64" : "x64";
        String extension = SystemContext.isWindows() ? ".zip" : ".tar.gz";
        String archiveUrl = "https://aka.ms/download-jdk/microsoft-jdk-" + version + "-" + os + "-" + arch + extension;
        String checksumText = NetworkService.downloadToString(archiveUrl + ".sha256sum.txt");
        String sha256 = parseSha256(checksumText);
        if (sha256 == null) throw new IOException("sidecar не содержит корректную SHA-256 сумму");
        return new JavaArchiveSource("Microsoft OpenJDK " + version, archiveUrl, sha256, extension);
    }

    private List<JavaArchiveSource> getTemurinSources(int version) throws IOException {
        String os = SystemContext.isWindows() ? "windows" : SystemContext.isMac() ? "mac" : "linux";
        String arch = SystemContext.isARM64() ? "aarch64" : "x64";
        String extension = SystemContext.isWindows() ? ".zip" : ".tar.gz";
        String repo = "https://api.github.com/repos/adoptium/temurin" + version + "-binaries/releases/latest";
        String releaseJson = NetworkService.downloadToString(repo);
        JsonObject release = JsonParser.parseString(releaseJson).getAsJsonObject();
        JsonArray assets = release.getAsJsonArray("assets");
        String assetPrefix = "OpenJDK" + version + "U-jre_" + arch + "_" + os + "_hotspot_";
        JsonObject matchingAsset = null;
        for (int i = 0; assets != null && i < assets.size(); i++) {
            JsonObject asset = assets.get(i).getAsJsonObject();
            String name = getJsonString(asset, "name");
            if (name != null && name.startsWith(assetPrefix) && name.endsWith(extension)) {
                matchingAsset = asset;
                break;
            }
        }
        if (matchingAsset == null) throw new IOException("GitHub release не содержит JRE для " + os + "/" + arch);

        String directUrl = getJsonString(matchingAsset, "browser_download_url");
        String assetName = getJsonString(matchingAsset, "name");
        String checksumText = NetworkService.downloadToString(directUrl + ".sha256.txt");
        String sha256 = parseSha256(checksumText);
        if (sha256 == null) throw new IOException("GitHub sidecar не содержит корректную SHA-256 сумму");

        List<JavaArchiveSource> sources = new ArrayList<>();
        String adoptiumOs = SystemContext.isWindows() ? "windows" : SystemContext.isMac() ? "mac" : "linux";
        String adoptiumUrl = "https://api.adoptium.net/v3/binary/latest/" + version
            + "/ga/" + adoptiumOs + "/" + arch + "/jre/hotspot/normal/eclipse";
        sources.add(new JavaArchiveSource("Adoptium API " + version, adoptiumUrl, sha256, extension));
        sources.add(new JavaArchiveSource("GitHub Temurin " + assetName, directUrl, sha256, extension));
        return sources;
    }

    private String getJsonString(JsonObject object, String property) {
        return object.has(property) && !object.get(property).isJsonNull()
                ? object.get(property).getAsString() : null;
    }

    private String parseSha256(String text) {
        if (text == null) return null;
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(?i)\\b([0-9a-f]{64})\\b").matcher(text);
        return matcher.find() ? matcher.group(1) : null;
    }

    public static void verifyJavaBinary(File javaBin, int expectedMajor) throws IOException {
        if (javaBin == null || !javaBin.isFile()) {
            throw new IOException("Java-бинарник не найден: " + (javaBin == null ? "null" : javaBin.getAbsolutePath()));
        }
        if (!javaBin.canExecute()) {
            SystemContext.makeExecutable(javaBin);
        }
        if (!javaBin.canExecute()) {
            throw new IOException("Java-бинарник не исполняемый: " + javaBin.getAbsolutePath());
        }
        if (javaBin.length() < 1024) {
            throw new IOException("Java " + expectedMajor + ": бинарник повреждён или пустой (размер "
                    + javaBin.length() + " байт): " + javaBin.getAbsolutePath());
        }

        Process process = null;
        Thread outputReader = null;
        StringBuilder output = new StringBuilder();
        try {
            ProcessBuilder pb = new ProcessBuilder(javaBin.getAbsolutePath(), "-version");
            pb.redirectErrorStream(true);
            process = pb.start();

            final Process capturedProcess = process;
            java.io.InputStream input = capturedProcess.getInputStream();
            outputReader = new Thread(() -> {
                byte[] buffer = new byte[4096];
                int read;
                try {
                    int total = 0;
                    while ((read = input.read(buffer)) != -1) {
                        if (total < 16384) {
                            int keep = Math.min(read, 16384 - total);
                            String chunk = new String(buffer, 0, keep, java.nio.charset.StandardCharsets.UTF_8);
                            synchronized (output) {
                                output.append(chunk);
                            }
                            total += keep;
                        }
                    }
                } catch (IOException ignored) {
                }
            }, "java-version-output");
            outputReader.setDaemon(true);
            outputReader.start();

            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                if (outputReader != null) outputReader.join(1000);
                throw new IOException("Проверка java -version Java " + expectedMajor
                        + " превысила таймаут 10 секунд");
            }
            int exitCode = process.exitValue();
            outputReader.join(1000);

            if (exitCode != 0) {
                throw new IOException("Проверка java -version Java " + expectedMajor
                        + " завершилась с кодом " + exitCode);
            }

            String text;
            synchronized (output) {
                text = output.toString().trim();
            }
            if (text.isEmpty()) {
                throw new IOException("Java " + expectedMajor + " не выдала версию");
            }

            java.util.regex.Matcher versionMatcher = java.util.regex.Pattern
                    .compile("(?i)\\bversion\\s+\"([^\"]+)\"")
                    .matcher(text);
            if (!versionMatcher.find()) {
                throw new IOException("Java " + expectedMajor + " не выдала версию");
            }

            String reportedVersion = versionMatcher.group(1).trim();
            int actualMajor;
            if (reportedVersion.startsWith("1.")) {
                java.util.regex.Matcher legacy = java.util.regex.Pattern
                        .compile("^1\\.(\\d+)").matcher(reportedVersion);
                if (!legacy.find()) {
                    throw new IOException("Java " + expectedMajor + " не выдала версию");
                }
                actualMajor = Integer.parseInt(legacy.group(1));
            } else {
                java.util.regex.Matcher modern = java.util.regex.Pattern
                        .compile("^(\\d+)" ).matcher(reportedVersion);
                if (!modern.find()) {
                    throw new IOException("Java " + expectedMajor + " не выдала версию");
                }
                actualMajor = Integer.parseInt(modern.group(1));
            }

            if (actualMajor != expectedMajor) {
                throw new IOException("Java " + expectedMajor + ": ожидалась версия "
                        + expectedMajor + ", получена " + reportedVersion);
            }
        } catch (InterruptedException interrupted) {
            if (process != null && process.isAlive()) process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Проверка Java " + expectedMajor + " прервана", interrupted);
        } catch (IOException io) {
            throw io;
        }
    }

    private void verifyJava(File javaBin, int version) throws IOException {
        verifyJavaBinary(javaBin, version);
    }

    /**
     * Публичный метод для тестов: распаковать произвольный архив (zip или tar.gz)
     * в указанную папку. Позволяет проверять безопасность и корректность работы
     * unpack-утилит.
     */
    public static void unpackArchive(File archive, File targetDir) throws IOException {
        String name = archive.getName().toLowerCase();
        JavaService helper = new JavaService("");
        if (name.endsWith(".zip")) {
            helper.safeUnzip(archive, targetDir);
        } else {
            helper.safeUntarGz(archive, targetDir);
        }
        helper.stripSingleTopLevelFolder(targetDir);
    }

    /**
     * Восстановить критические библиотеки Java (перенесено из FallbackJavaResolver)
     */
    public static boolean ensureRequiredLibs(String javaLibDir) {
        LogService.info("[JavaService] Проверка критических файлов Java для " + SystemContext.getCurrentOS().name + "...");
        List<String> requiredLibs = SystemContext.getJavaRequiredLibraries();
        boolean allLibsFound = true;

        for (String libName : requiredLibs) {
            if (!ensureLib(javaLibDir, libName)) {
                allLibsFound = false;
            }
        }

        String[] requiredConfigs = {"jvm.cfg"};
        boolean allConfigsFound = true;
        for (String configName : requiredConfigs) {
            if (!ensureConfig(javaLibDir, configName)) {
                allConfigsFound = false;
            }
        }

        return allLibsFound && allConfigsFound;
    }

    private static boolean ensureLib(String javaLibDir, String libName) {
        File libDir = new File(javaLibDir);
        
        // Первый вариант: ищем в стандартном месте (Java 17)
        File lib = new File(libDir, libName);
        if (lib.exists()) {
            LogService.info("[JavaService] " + libName + " найден в lib/");
            return true;
        }

        // Второй вариант: ищем в подпапках для Java 8 (lib/amd64/, lib/amd64/server/, и т.д.)
        String[] possiblePaths = {
            "lib" + File.separator + libName,
            "lib" + File.separator + "amd64" + File.separator + libName,
            "lib" + File.separator + "amd64" + File.separator + "server" + File.separator + libName,
            "lib" + File.separator + "server" + File.separator + libName,
            "jre" + File.separator + "lib" + File.separator + "amd64" + File.separator + libName,
            "jre" + File.separator + "lib" + File.separator + "amd64" + File.separator + "server" + File.separator + libName,
        };

        for (String path : possiblePaths) {
            File candidate = new File(javaLibDir, path);
            if (candidate.exists()) {
                LogService.info("[JavaService] " + libName + " найден в: " + path);
                return true;
            }
        }

        // Библиотека не найдена ни в одном из ожидаемых мест
        LogService.error("[JavaService] Критическая ошибка: " + libName + " не найден в скачанной JRE");
        LogService.error("[JavaService]    Базовая папка: " + libDir.getAbsolutePath());
        LogService.error("[JavaService]    Проверены пути:");
        for (String path : possiblePaths) {
            LogService.error("[JavaService]      - " + path);
        }
        LogService.error("[JavaService]    Проверьте:");
        LogService.error("[JavaService]    1. Была ли успешно загружена JRE");
        LogService.error("[JavaService]    2. Была ли корректно распакована");
        LogService.error("[JavaService]    3. Хватает ли места на диске");
        
        return false;
    }

    private static boolean ensureConfig(String javaLibDir, String configName) {
        File libDir = new File(javaLibDir);
        
        // Первый вариант: ищем в стандартном месте (Java 17)
        File configFile = new File(libDir, configName);
        if (configFile.exists()) {
            LogService.info("[JavaService] " + configName + " присутствует");
            return true;
        }

        // Второй вариант: ищем в подпапках для Java 8
        String[] possiblePaths = {
            configName,
            "amd64" + File.separator + configName,
            "server" + File.separator + configName,
            "amd64" + File.separator + "server" + File.separator + configName,
            "jre" + File.separator + configName,
            "jre" + File.separator + "amd64" + File.separator + configName,
        };

        for (String path : possiblePaths) {
            File candidate = new File(libDir, path);
            if (candidate.exists()) {
                LogService.info("[JavaService] " + configName + " найден в: " + path);
                return true;
            }
        }

        // Конфиг не найден - это критическая ошибка
        LogService.error("[JavaService] Критическая ошибка: " + configName + " не найден в скачанной JRE");
        LogService.error("[JavaService]    Базовая папка: " + libDir.getAbsolutePath());
        LogService.error("[JavaService]    Проверены пути:");
        for (String path : possiblePaths) {
            LogService.error("[JavaService]      - " + path);
        }
        LogService.error("[JavaService]    НЕ используем файлы из системной Java во избежание крашей!");
        
        return false;
    }

    // --- утилиты распаковки и безопасности пути ---

    /**
     * Распаковывает ZIP-архив в целевую папку, предотвращая "zip slip".
     */
    private void safeUnzip(File archive, File targetDir) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(archive))) {
            ZipEntry entry;
            byte[] buffer = new byte[8192];
            int entryCount = 0;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                File outFile = new File(targetDir, entry.getName()).getCanonicalFile();
                if (!outFile.getAbsolutePath().startsWith(targetDir.getCanonicalPath() + File.separator)) {
                    throw new IOException("Zip entry outside target dir: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    outFile.mkdirs();
                } else {
                    outFile.getParentFile().mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        int len;
                        while ((len = zis.read(buffer)) > 0) {
                            fos.write(buffer, 0, len);
                        }
                    }
                }
            }
            LogService.info("[JavaService] ZIP архива распакован успешно (" + entryCount + " файлов)");
        }
    }

    /**
     * Распаковывает tar.gz архив без внешних зависимостей (простая реализация).
     */
    private void safeUntarGz(File archive, File targetDir) throws IOException {
        // для Unix-подобных систем пробуем сначала системную утилиту tar, она корректно обрабатывает
        // символьные ссылки и права. Если она недоступна или завершилась с ошибкой, используем
        // встроенный распаковщик.
        if (!SystemContext.isWindows()) {
            Process process = null;
            try {
                ProcessBuilder pb = new ProcessBuilder("tar", "-xzf", archive.getAbsolutePath(), "-C", targetDir.getAbsolutePath());
                pb.inheritIO();
                process = pb.start();
                if (process.waitFor(5, TimeUnit.MINUTES)) {
                    int exit = process.exitValue();
                    if (exit != 0) {
                        LogService.warn("[JavaService] Системный tar вернул " + exit + ", пробуем встроенный распаковщик");
                    } else {
                    LogService.info("[JavaService] Распаковка через системный tar прошла успешно");
                    return;
                    }
                } else {
                    process.destroyForcibly();
                    process.waitFor(5, TimeUnit.SECONDS);
                    LogService.warn("[JavaService] Системный tar превысил таймаут 5 минут, пробуем встроенный распаковщик");
                }
            } catch (InterruptedException interrupted) {
                if (process != null) process.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new IOException("Распаковка Java прервана", interrupted);
            } catch (IOException t) {
                LogService.warn("[JavaService] Не удалось запустить системный tar: " + t.getMessage());
            }
        }
        try (FileInputStream fis = new FileInputStream(archive);
             java.util.zip.GZIPInputStream gis = new java.util.zip.GZIPInputStream(fis)) {
            extractTarStream(gis, targetDir);
        }
    }

    private void extractTarStream(java.io.InputStream is, File targetDir) throws IOException {
        byte[] header = new byte[512];
        while (true) {
            int read = is.readNBytes(header, 0, header.length);
            if (read != header.length) throw new IOException("Incomplete tar header");
            boolean empty = true;
            for (byte b : header) if (b != 0) { empty = false; break; }
            if (empty) break;

            String name = new String(header, 0, 100).trim();
            long size = parseOctal(header, 124, 12);
            int type = header[156];
            File outFile = new File(targetDir, name).getCanonicalFile();
            if (!outFile.getAbsolutePath().startsWith(targetDir.getCanonicalPath() + File.separator)) {
                throw new IOException("Tar entry outside target dir: " + name);
            }
            if (type == '5') {
                outFile.mkdirs();
            } else {
                outFile.getParentFile().mkdirs();
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    long remaining = size;
                    byte[] buf = new byte[8192];
                    while (remaining > 0) {
                        int toRead = (int) Math.min(buf.length, remaining);
                        int n = is.readNBytes(buf, 0, toRead);
                        if (n != toRead) throw new IOException("Incomplete tar entry: " + name);
                        fos.write(buf, 0, n);
                        remaining -= n;
                    }
                }
            }
            long skip = (512 - (size % 512)) % 512;
            if (skip > 0) {
                if (is.readNBytes((int) skip).length != skip) {
                    throw new IOException("Incomplete tar entry padding: " + name);
                }
            }
        }
        LogService.info("[JavaService] tar.gz архив распакован успешно");
    }

    private long parseOctal(byte[] buf, int offset, int length) {
        long result = 0;
        for (int i = offset; i < offset + length; i++) {
            byte b = buf[i];
            if (b >= '0' && b <= '7') {
                result = (result << 3) + (b - '0');
            }
        }
        return result;
    }

    /**
     * Если в каталоге targetDir ровно один подкаталог, переместить его содержимое наверх.
     */
    private void stripSingleTopLevelFolder(File targetDir) throws IOException {
        File[] list = targetDir.listFiles();
        if (list == null || list.length == 0) return;
        // считаем только видимые элементы (игнорируем dotfiles и лог-файлы)
        List<File> visible = new ArrayList<>();
        for (File f : list) {
            if (f.getName().startsWith(".")) continue;
            visible.add(f);
        }
        if (visible.size() != 1) return;
        File only = visible.get(0);
        if (!only.isDirectory()) return;
        File[] inner = only.listFiles();
        if (inner == null) return;
        for (File f : inner) {
            Files.move(f.toPath(), new File(targetDir, f.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        only.delete();
    }

    /**
     * Ищет исполняемый файл рекурсивно внутри директории. Возвращает найденный файл или null.
     * Этот метод публичен для тестов.
     */
    public File findExecutableRecursively(File dir, String name) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isDirectory()) {
                File res = findExecutableRecursively(f, name);
                if (res != null) return res;
            } else if (f.getName().equals(name) && f.canExecute()) {
                return f;
            }
        }
        return null;
    }

    private void makeJavaExecutable(File dir) {
        File binDir = new File(dir, "bin");
        if (!binDir.isDirectory()) return;
        File[] files = binDir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isFile()) SystemContext.makeExecutable(file);
        }
    }

    private void moveDirectoryWithRetry(File source, File destination) throws IOException {
        IOException lastError = null;
        for (int attempt = 1; attempt <= 5; attempt++) {
            checkInstallCancelled();
            try {
                Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException error) {
                lastError = error;
                if (!isRetryableMoveError(error)
                        || attempt == 5) throw error;
                try {
                    Thread.sleep(300L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Установка Java прервана", interrupted);
                }
            }
        }
        throw lastError;
    }

    private boolean isRetryableMoveError(IOException error) {
        if (error instanceof AccessDeniedException) return true;
        if (error instanceof NoSuchFileException
                || error instanceof FileAlreadyExistsException
                || error instanceof DirectoryNotEmptyException
                || error instanceof NotDirectoryException
                || error instanceof AtomicMoveNotSupportedException) return false;
        return error instanceof FileSystemException;
    }
}
