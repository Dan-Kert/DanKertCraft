package md.dankert.dankertcraft.core;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import md.dankert.dankertcraft.config.ConfigManager;
import md.dankert.dankertcraft.utils.LogService;
import md.dankert.dankertcraft.utils.InstanceConfigHelper;
import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.function.Consumer;

public class GameLauncher {
    private final String workDir;
    private final Gson gson = new Gson();
    private volatile Consumer<String> gameOutputListener = line -> { };
    private final StringBuilder incompatibilityDetails = new StringBuilder();

    public void setGameOutputListener(Consumer<String> listener) {
        gameOutputListener = listener == null ? line -> { } : listener;
    }

    public String getFabricIncompatibilityDetails() {
        synchronized (incompatibilityDetails) { return incompatibilityDetails.toString(); }
    }

    private int detectJavaMajorVersion(String javaExec) {
        Process process = null;
        try {
            process = new ProcessBuilder(javaExec, "-version").redirectErrorStream(true).start();
            byte[] output = process.getInputStream().readAllBytes();
            if (!process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return 0;
            }
            Matcher matcher = Pattern.compile("version \\\"(?:1\\.)?(\\d+)").matcher(new String(output, StandardCharsets.UTF_8));
            return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
        } catch (Exception error) {
            if (process != null) process.destroyForcibly();
            LogService.warn("[GameLauncher] Не удалось определить версию выбранной Java: " + error.getMessage());
            return 0;
        }
    }

    private static class MemorySetting {
        private final long megabytes;
        private final String xmxArgument;

        private MemorySetting(long megabytes, String xmxArgument) {
            this.megabytes = megabytes;
            this.xmxArgument = xmxArgument;
        }
    }

    private MemorySetting parseMemorySetting(String rawValue) {
        String value = rawValue == null ? "" : rawValue.trim();
        Matcher matcher = Pattern.compile("(?i)^(\\d+(?:[.,]\\d+)?)([gm]?)$").matcher(value);
        if (!matcher.matches()) {
            LogService.warn("[GameLauncher] Некорректное значение RAM '" + rawValue + "'; используется 4G");
            return new MemorySetting(4096L, "-Xmx4G");
        }

        try {
            double amount = Double.parseDouble(matcher.group(1).replace(',', '.'));
            String unit = matcher.group(2).toUpperCase();
            double megabytes = unit.equals("M") ? amount : amount * 1024.0;
            if (!Double.isFinite(megabytes) || megabytes <= 0 || megabytes > Long.MAX_VALUE) {
                throw new NumberFormatException("RAM is outside the supported range");
            }
            long roundedMegabytes = Math.round(megabytes);
            return new MemorySetting(roundedMegabytes, "-Xmx" + roundedMegabytes + "M");
        } catch (NumberFormatException error) {
            LogService.warn("[GameLauncher] Некорректное значение RAM '" + rawValue + "'; используется 4G");
            return new MemorySetting(4096L, "-Xmx4G");
        }
    }

    private MemorySetting limitMemoryToAvailable(MemorySetting requested) {
        try {
            java.lang.management.OperatingSystemMXBean operatingSystem = ManagementFactory.getOperatingSystemMXBean();
            if (operatingSystem instanceof com.sun.management.OperatingSystemMXBean) {
                long totalBytes = ((com.sun.management.OperatingSystemMXBean) operatingSystem).getTotalMemorySize();
                if (totalBytes > 0) {
                    double requestedBytes = requested.megabytes * 1_048_576.0;
                    if (requestedBytes > totalBytes * 0.9) {
                        long availableMegabytes = (long) Math.floor(totalBytes * 0.8 / (1024.0 * 1024.0));
                        availableMegabytes = (availableMegabytes / 256L) * 256L;
                        if (availableMegabytes > 0) {
                            LogService.warn("[GameLauncher] Запрошенный Xmx " + requested.megabytes
                                    + " МБ превышает доступную память; используется " + availableMegabytes + " МБ");
                            return new MemorySetting(availableMegabytes, "-Xmx" + availableMegabytes + "M");
                        }
                    }
                }
            }
        } catch (Exception error) {
            LogService.warn("[GameLauncher] Не удалось проверить объём физической памяти: " + error.getMessage());
        }
        return requested;
    }

    public GameLauncher(String workDir) {
        this.workDir = workDir;
    }

    private VersionData tryReadFastLaunchData(JsonObject config, String mcVersion, String instanceName,
                                             boolean isFabric, MinecraftInstaller installer,
                                             FabricManager fabricManager) throws IOException {
        if (!config.has("downloaded") || !config.get("downloaded").isJsonPrimitive()
            || !config.getAsJsonPrimitive("downloaded").isBoolean()
                || !config.get("downloaded").getAsBoolean()) {
            return null;
        }

        File versionDir = new File(workDir, "versions" + File.separator + mcVersion);
        File jsonFile = new File(versionDir, mcVersion + ".json");
        File jarFile = new File(versionDir, mcVersion + ".jar");
        if (!jsonFile.isFile() || !jarFile.isFile()) return null;

        VersionData data;
        try (java.io.Reader reader = new java.io.FileReader(jsonFile)) {
            data = gson.fromJson(reader, VersionData.class);
        }
        if (data == null || !mcVersion.equals(data.id) || !areLibrariesAvailable(data, installer)) return null;

        if (data.assetIndex != null && data.assetIndex.id != null) {
            File index = new File(workDir, "assets/indexes/" + data.assetIndex.id + ".json");
            if (!index.isFile()) return null;
        }

        if (isFabric) {
            String loaderVersion = fabricManager.resolveLoaderVersion(mcVersion, instanceName);
            File profileJson = fabricManager.findCachedProfile(mcVersion, loaderVersion);
            if (!profileJson.isFile()) return null;
            try (java.io.Reader reader = new java.io.FileReader(profileJson)) {
                VersionData fabricData = gson.fromJson(reader, VersionData.class);
                if (fabricData == null || !areLibrariesAvailable(fabricData, installer)) return null;
            }
        }
        return data;
    }

    private boolean areLibrariesAvailable(VersionData data, MinecraftInstaller installer) {
        if (data.libraries == null) return true;
        for (VersionData.Library library : data.libraries) {
            if (!installer.isLibraryAllowed(library)) continue;

            String classpathPath = installer.getLibraryClasspathPath(library);
            if (classpathPath != null && !new File(workDir, "libraries" + File.separator + classpathPath).isFile()) {
                return false;
            }

            VersionData.Artifact nativeArtifact = MinecraftInstaller.selectNativeArtifact(library,
                    getCurrentOsFamily());
            if (nativeArtifact != null) {
                if (nativeArtifact.path == null || !new File(workDir, "libraries" + File.separator + nativeArtifact.path).isFile()) {
                    return false;
                }
            }
        }
        return true;
    }

    private String getCurrentOsFamily() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) return "windows";
        if (os.contains("mac")) return "osx";
        return "linux";
    }

    private boolean isRuntimeJavaReady(int version, String executableName) {
        File runtimeDir = new File(workDir, "runtime/java" + version);
        File javaBin = new File(runtimeDir, "bin/" + executableName);
        File marker = new File(runtimeDir, ".installed-ok");
        if (!javaBin.isFile() || !javaBin.canExecute() || !marker.isFile()) return false;
        try {
            JavaService.verifyJavaBinary(javaBin, version);
            return true;
        } catch (IOException error) {
            LogService.warn("[GameLauncher] Java " + version + " не готова для быстрого запуска: " + error.getMessage());
            return false;
        }
    }

    private boolean isLinkOrReparsePoint(java.nio.file.Path path) {
        if (Files.isSymbolicLink(path)) return true;
        try {
            Object reparsePoint = Files.getAttribute(path, "dos:reparsePoint", java.nio.file.LinkOption.NOFOLLOW_LINKS);
            if (Boolean.TRUE.equals(reparsePoint)) return true;
        } catch (Exception ignored) {}
        try {
            Object attributes = Files.getAttribute(path, "dos:attributes", java.nio.file.LinkOption.NOFOLLOW_LINKS);
            return attributes instanceof Number && ((((Number) attributes).intValue() & 0x400) != 0);
        } catch (Exception ignored) {
            return false;
        }
    }

    private void migrateOldLegacyUserHome(File instanceDir) {
        File oldHomeDir = new File(instanceDir, ".home");
        File oldLink = new File(oldHomeDir, ".minecraft");
        java.nio.file.Path oldLinkPath = oldLink.toPath();
        if (!Files.exists(oldLinkPath, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return;

        if (isLinkOrReparsePoint(oldLinkPath)) {
            try {
                Files.delete(oldLinkPath);
                LogService.info("[GameLauncher] Удалена старая ссылка legacy user.home: " + oldLink.getAbsolutePath());
            } catch (Exception error) {
                LogService.warn("[GameLauncher] Не удалось удалить старую ссылку legacy user.home "
                        + oldLink.getAbsolutePath() + ": " + error.getMessage());
            }
        }

        try {
            java.nio.file.DirectoryStream<java.nio.file.Path> stream = Files.newDirectoryStream(oldHomeDir.toPath());
            boolean empty = !stream.iterator().hasNext();
            stream.close();
            if (empty) Files.deleteIfExists(oldHomeDir.toPath());
        } catch (Exception ignored) {}
    }

    private boolean prepareLegacyUserHome(File instanceDir, boolean isWindows) {
        migrateOldLegacyUserHome(instanceDir);

        File homeDir = getLegacyHomeDir(instanceDir);
        File minecraftLink = new File(homeDir, ".minecraft");
        java.nio.file.Path minecraftLinkPath = minecraftLink.toPath();

        try {
            Files.createDirectories(homeDir.toPath());
            if (Files.exists(minecraftLinkPath, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                if (isLinkOrReparsePoint(minecraftLinkPath)) {
                    boolean pointsToInstance = false;
                    try {
                        pointsToInstance = Files.isSameFile(minecraftLinkPath, instanceDir.toPath());
                    } catch (Exception ignored) {}
                    if (pointsToInstance) return true;

                    try {
                        Files.delete(minecraftLinkPath);
                    } catch (Exception deleteError) {
                        LogService.warn("[GameLauncher] Не удалось удалить сломанную или неправильную legacy-ссылку "
                                + minecraftLink.getAbsolutePath() + ": " + deleteError.getMessage());
                        return false;
                    }
                } else {
                    LogService.warn("[GameLauncher] " + minecraftLink.getAbsolutePath()
                            + " является обычной папкой или файлом; legacy-ссылка не заменяется, запуск продолжится без перенаправления");
                    return false;
                }
            }

            try {
                Files.createSymbolicLink(minecraftLinkPath, instanceDir.toPath());
                LogService.info("[GameLauncher] Создана legacy-ссылка " + minecraftLink.getAbsolutePath()
                        + " -> " + instanceDir.getAbsolutePath());
                return true;
            } catch (Exception symbolicLinkError) {
                if (isWindows) {
                    try {
                        String command = "mklink /J \"" + minecraftLink.getAbsolutePath()
                                + "\" \"" + instanceDir.getAbsolutePath() + "\"";
                        Process junction = new ProcessBuilder("cmd.exe", "/c", command)
                                .redirectErrorStream(true).start();
                        if (junction.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)
                                && junction.exitValue() == 0
                                && Files.isSameFile(minecraftLinkPath, instanceDir.toPath())) {
                            LogService.info("[GameLauncher] Создан Windows junction для legacy user.home");
                            return true;
                        }
                        junction.destroyForcibly();
                    } catch (Exception junctionError) {
                        LogService.warn("[GameLauncher] Не удалось создать Windows junction для legacy user.home: "
                                + junctionError.getMessage());
                    }
                }
                LogService.warn("[GameLauncher] Не удалось подготовить legacy-ссылку "
                        + minecraftLink.getAbsolutePath() + "; запуск продолжится без перенаправления: "
                        + symbolicLinkError.getMessage());
                return false;
            }
        } catch (Exception error) {
            LogService.warn("[GameLauncher] Не удалось подготовить legacy user.home в "
                    + homeDir.getAbsolutePath() + ": " + error.getMessage()
                    + "; запуск продолжится без перенаправления");
            return false;
        }
    }

    private File getLegacyHomeDir(File instanceDir) {
        return new File(new File(workDir, "legacy-home"), instanceDir.getName());
    }

    // Добавляем возможность принимать ProgressListener, если хотим видеть прогресс запуска
    public Process launch(String instanceName, String ram, String username, ProgressListener listener) throws Exception {
        MinecraftInstaller installer = MinecraftInstaller.getInstance(workDir);
        return launch(instanceName, ram, username, listener, installer.newContext(listener));
    }

    public Process launch(String instanceName, String ram, String username, ProgressListener listener,
                          InstallContext installContext) throws Exception {
        if (installContext == null) installContext = MinecraftInstaller.getInstance(workDir).newContext(listener);
        installContext.setListener(listener);
        // Windows-specific: проверяем архитектуру системы
        String osName = System.getProperty("os.name").toLowerCase();
        String osArch = System.getProperty("os.arch").toLowerCase();
        boolean isWindows = osName.contains("win");
        boolean is32bit = osArch.contains("x86") && !osArch.contains("x86_64");
        
        LogService.info("[GameLauncher] 🖥️ Платформа: " + (isWindows ? "Windows" : "Unix-подобная") + " (" + osArch + ")");
        MemorySetting memory = limitMemoryToAvailable(parseMemorySetting(ram));
        LogService.info("[GameLauncher] Параметры запуска — RAM: " + memory.xmxArgument.substring("-Xmx".length()) + ", ник: " + username);
        
        if (is32bit) {
            LogService.warn("[GameLauncher] ⚠️ 32-bit система обнаружена! Рекомендуется 64-bit Java для лучшей производительности");
        }
        
        // 1. ПУТИ СБОРКИ
        File instanceDir = new File(workDir, "instances" + File.separator + instanceName);
        if (!instanceDir.exists()) instanceDir.mkdirs();

        // Используем утилиту конфигурации, чтобы единообразно читать и мигрировать данные
        String mcVersion;
        String javaVersion = "Auto"; // значение по умолчанию
        JsonObject instanceJson = null;
        File configFile = new File(instanceDir, "instance.json");
        if (configFile.exists()) {
            instanceJson = InstanceConfigHelper.loadInstanceConfig(workDir, instanceName);
            mcVersion = InstanceConfigHelper.getGameVersion(instanceJson);
            javaVersion = InstanceConfigHelper.getJavaVersion(instanceJson);
            LogService.info("[GameLauncher] 🔧 Версия Java из конфига: " + javaVersion);
        } else {
            mcVersion = instanceName.split("-")[0];
        }

        MinecraftInstaller installer = MinecraftInstaller.getInstance(workDir);
        FabricManager fabric = new FabricManager(workDir);
        boolean isFabric = instanceName.contains("-fabric");

        boolean useSystemJava = javaVersion != null && javaVersion.equalsIgnoreCase("System");
        boolean automaticJava = javaVersion == null || javaVersion.trim().isEmpty()
                || javaVersion.equalsIgnoreCase("Auto");
        int selectedJavaVersion = 0;
        if (!automaticJava && !useSystemJava) {
            String digits = javaVersion.replaceAll("[^0-9]", "");
            if (digits.isEmpty()) {
                automaticJava = true;
            } else {
                selectedJavaVersion = Integer.parseInt(digits);
            }
        }
        boolean forceJava8 = (mcVersion.startsWith("1.0") || mcVersion.startsWith("a")
                || mcVersion.startsWith("b") || mcVersion.startsWith("c"))
                && automaticJava;

        VersionData vanillaData = null;
        VersionData launchData = null;
        boolean fastLaunch = false;
        boolean javaMissingForFastLaunch = false;

        if (listener != null) listener.onProgress("Проверка файлов игры", 0, 100, 0);
        if (instanceJson != null) {
            try {
                vanillaData = tryReadFastLaunchData(instanceJson, mcVersion, instanceName, isFabric, installer, fabric);
                if (vanillaData != null) {
                    fastLaunch = true;
                }
            } catch (Exception e) {
                LogService.warn("[GameLauncher] Быстрый запуск недоступен: " + e.getMessage());
            }
            if (fastLaunch && automaticJava) {
                selectedJavaVersion = installer.getRequiredJavaVersion(mcVersion, vanillaData);
            }
            if (fastLaunch && !automaticJava && !useSystemJava) {
                checkExplicitJavaSelection(mcVersion, vanillaData, selectedJavaVersion);
            }
            if (automaticJava) {
                selectedJavaVersion = installer.getRequiredJavaVersion(mcVersion, vanillaData);
                LogService.info("[GameLauncher] Требуется Java " + selectedJavaVersion
                        + " по проверенному JSON Minecraft " + mcVersion);
            }
            if (fastLaunch && !useSystemJava) {
                String executableName = osName.contains("win") ? "java.exe" : "java";
                if (!isRuntimeJavaReady(selectedJavaVersion, executableName)
                        || (forceJava8 && !isRuntimeJavaReady(8, executableName))) {
                    fastLaunch = false;
                    javaMissingForFastLaunch = true;
                    vanillaData = null;
                }
            }
        }

        if (fastLaunch) {
            LogService.info("[GameLauncher] Быстрый запуск: локальные файлы сборки используются без сетевой проверки");
            if (isFabric) {
                String loaderVersion = fabric.resolveLoaderVersion(mcVersion, instanceName);
                launchData = fabric.loadCachedProfile(mcVersion, loaderVersion);
                if (launchData == null) throw new Exception("Сохранённый Fabric profile недоступен для loader " + loaderVersion);
                LogService.info("[Fabric] Быстрый запуск с Loader " + loaderVersion);
            }
        } else {
            if (javaMissingForFastLaunch) {
                LogService.info("[GameLauncher] Докачка файлов: Java не установлена; выполняется обычная проверка и загрузка недостающих файлов");
            } else {
                LogService.info("[GameLauncher] Докачка файлов: выполняется обычная проверка и загрузка недостающих файлов");
            }
            try {
                vanillaData = installer.prepare(mcVersion, javaVersion, listener, installContext);
            } catch (Exception e) {
                if (installContext.isCancelled()) {
                    throw new java.util.concurrent.CancellationException("Подготовка запуска отменена");
                }
                LogService.error("[GameLauncher] Не удалось загрузить файлы: " + e.getMessage());
                File jsonFile = new File(workDir, "versions/" + mcVersion + "/" + mcVersion + ".json");
                if (!jsonFile.isFile()) {
                    throw new Exception("Файлы игры не найдены и не удалось загрузить их из интернета");
                }
                try (java.io.Reader reader = new java.io.FileReader(jsonFile)) {
                    vanillaData = gson.fromJson(reader, VersionData.class);
                    if (vanillaData == null || !mcVersion.equals(vanillaData.id)) {
                        throw new Exception("Не удалось докачать файлы игры: локальный JSON не соответствует версии " + mcVersion
                                + ". Проверьте интернет и повторите");
                    }
                    if (!areLibrariesAvailable(vanillaData, installer)) {
                        throw new Exception("Не удалось докачать файлы игры: отсутствуют необходимые библиотеки. Проверьте интернет и повторите");
                    }
                    File fallbackClientJar = new File(workDir, "versions/" + mcVersion + "/" + mcVersion + ".jar");
                    if (!fallbackClientJar.isFile()) {
                        throw new Exception("Не удалось докачать файлы игры: отсутствует client jar. Проверьте интернет и повторите");
                    }
                    if (vanillaData.assetIndex != null && vanillaData.assetIndex.id != null
                            && !new File(workDir, "assets/indexes/" + vanillaData.assetIndex.id + ".json").isFile()) {
                        throw new Exception("Не удалось докачать файлы игры: отсутствует индекс ресурсов. Проверьте интернет и повторите");
                    }
                    LogService.warn("[GameLauncher] prepare не удалось, локальные файлы проверки пройдены; используется запасной запуск для " + mcVersion);
                }
            }
        }

        if (!automaticJava && !useSystemJava) {
            checkExplicitJavaSelection(mcVersion, vanillaData, selectedJavaVersion);
        }

        if (!useSystemJava && selectedJavaVersion <= 0) {
            throw new Exception("Не удалось определить требуемую Java для Minecraft " + mcVersion);
        }

        String javaExec;
        int launchJavaMajor = selectedJavaVersion;
        if (useSystemJava) {
            javaExec = isWindows ? "java.exe" : "java";
            javaExec = validateAndNormalizeJavaPath(javaExec, isWindows);
            launchJavaMajor = detectJavaMajorVersion(javaExec);
            int requiredJavaVersion = 0;
            try {
                requiredJavaVersion = installer.getRequiredJavaVersion(mcVersion, vanillaData);
            } catch (Exception versionCheckError) {
                LogService.warn("[GameLauncher] Не удалось определить требуемую Java для проверки System; "
                        + "запуск продолжится без проверки: " + versionCheckError.getMessage());
            }
            if (launchJavaMajor > 0 && requiredJavaVersion > 0 && launchJavaMajor < requiredJavaVersion) {
                throw new Exception("Нужна Java " + requiredJavaVersion + ", в системе Java "
                        + launchJavaMajor + ". Выберите Auto");
            }
            LogService.info("[GameLauncher] ✅ Используется системная Java по явному выбору пользователя");
        } else {
            String executableName = isWindows ? "java.exe" : "java";
            File runtimeDir = new File(workDir, "runtime/java" + selectedJavaVersion);
            File javaBin = new File(runtimeDir, "bin/" + executableName);
            File marker = new File(runtimeDir, ".installed-ok");
            if (!javaBin.isFile() || !javaBin.canExecute()) {
                Files.deleteIfExists(marker.toPath());
                throw new Exception("Не удалось установить Java " + selectedJavaVersion
                        + ": runtime/java" + selectedJavaVersion
                        + " отсутствует или не прошёл проверку (.installed-ok)");
            }
            verifyAndMarkExistingJava(javaBin, marker, selectedJavaVersion);
            javaExec = validateAndNormalizeJavaPath(javaBin.getAbsolutePath(), isWindows);
            LogService.info("[GameLauncher] ✅ Java валидирована: " + javaExec);

            // Для старых версий Java 8 нужна только при автоподборе; явный выбор пользователя сохраняется.
            if ((mcVersion.startsWith("1.0") || mcVersion.startsWith("a") || mcVersion.startsWith("b") || mcVersion.startsWith("c"))
                    && (javaVersion == null || javaVersion.isEmpty() || javaVersion.equalsIgnoreCase("Auto"))) {
                File java8Dir = new File(workDir, "runtime/java8");
                File java8Bin = new File(java8Dir, "bin/" + executableName);
                File java8Marker = new File(java8Dir, ".installed-ok");
                if (java8Bin.isFile() && java8Bin.canExecute()) {
                    verifyAndMarkExistingJava(java8Bin, java8Marker, 8);
                    LogService.info("[GameLauncher] 🔧 Принудительно используем Java 8 для " + mcVersion + ": " + java8Bin.getAbsolutePath());
                    javaExec = java8Bin.getAbsolutePath();
                } else {
                    Files.deleteIfExists(java8Marker.toPath());
                    throw new Exception("Не удалось установить Java 8: runtime/java8 отсутствует или не прошёл проверку (.installed-ok)");
                }
            }
        }

        List<String> fullClasspath = new ArrayList<>();
        File clientJar = new File(workDir, "versions/" + mcVersion + "/" + mcVersion + ".jar");

        boolean isModern = isModernVersion(mcVersion);

        if (!isModern && !isFabric) {
            fullClasspath.add(clientJar.getAbsolutePath());
            fullClasspath.addAll(installer.getLibrariesPaths(vanillaData));
        } else {
            fullClasspath.addAll(installer.getClasspath(vanillaData, mcVersion));
        }

        if (isFabric) {
            if (fastLaunch) {
                if (launchData == null) {
                    throw new Exception("Fabric-профиль отсутствует для быстрого запуска");
                }
            } else {
                if (listener != null) listener.onProgress("Загрузка Fabric", 50, 100, 0);
                String pinnedLoader = instanceJson != null && instanceJson.has("fabricLoader")
                        ? instanceJson.get("fabricLoader").getAsString() : null;
                launchData = fabric.prepare(mcVersion, pinnedLoader, instanceName, installContext);
            }
            fullClasspath = mergeFabricClasspath(fullClasspath, installer.getLibrariesPaths(launchData));
        } else {
            launchData = vanillaData;
        }

        if (fullClasspath.size() < 2) {
            String classpathError = "Нельзя запустить Minecraft: неполный classpath (найдено элементов: " + fullClasspath.size() + "). Проверьте скачивание библиотек.";
            LogService.error("[GameLauncher] " + classpathError);
            if (listener != null) listener.onProgress("Ошибка запуска: " + classpathError, 0, 100, 0);
            throw new Exception(classpathError);
        }
        if (isFabric) {
            LogService.info("[GameLauncher] Fabric classpath после разрешения конфликтов: "
                    + fullClasspath.size() + " элементов");
        }

        // 3. НАТИВЫ И ИСПРАВЛЕНИЕ ПРАВ
        if (listener != null) listener.onProgress("Распаковка нативов", 90, 100, 0);
        File nativesDir = new File(instanceDir, "natives");
        installer.extractNatives(vanillaData, nativesDir);
        if (isFabric && launchData != null && launchData != vanillaData) {
            installer.extractNatives(launchData, nativesDir);
        }
        fixNativesPermissions(nativesDir);

        String mainClass = determineMainClass(mcVersion, launchData, vanillaData, isFabric);

        if (vanillaData != null && vanillaData.assetIndex != null) {
            try {
                MinecraftInstaller.AssetLayout assetLayout = installer.readAssetLayout(vanillaData.assetIndex.id);
                if (assetLayout.mapToResources) {
                    File resourcesDirectory = new File(instanceDir, "resources");
                    boolean resourcesMissingOrEmpty = !resourcesDirectory.isDirectory()
                            || (resourcesDirectory.list() == null || resourcesDirectory.list().length == 0);
                    if (!fastLaunch || resourcesMissingOrEmpty) {
                        installer.syncMappedResources(vanillaData.assetIndex.id, instanceDir);
                    }
                } else if (assetLayout.virtual) {
                    installer.syncVirtualAssets(vanillaData.assetIndex.id);
                }
            } catch (Exception assetError) {
                LogService.warn("[GameLauncher] Не удалось подготовить legacy assets: " + assetError.getMessage());
            }
        }

        String assetsDirPath = new File(workDir, "assets").getAbsolutePath();
        if (vanillaData != null && vanillaData.assetIndex != null) {
            try {
                MinecraftInstaller.AssetLayout assetLayout = installer.readAssetLayout(vanillaData.assetIndex.id);
                if (assetLayout.mapToResources) {
                    assetsDirPath = new File(instanceDir, "resources").getAbsolutePath();
                } else if (assetLayout.virtual) {
                    assetsDirPath = new File(workDir, "assets" + File.separator + "virtual"
                            + File.separator + vanillaData.assetIndex.id).getAbsolutePath();
                }
            } catch (Exception ignored) {}
        }
        String gameDirPath = instanceDir.getAbsolutePath();
        if (isWindows) {
            gameDirPath = gameDirPath.replace("/", "\\");
            assetsDirPath = assetsDirPath.replace("/", "\\");
        }
        UUID offlineUuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes(StandardCharsets.UTF_8));
        String assetId = vanillaData.assetIndex != null && vanillaData.assetIndex.id != null
                ? vanillaData.assetIndex.id : "legacy";
        Map<String, String> placeholders = createArgumentPlaceholders(username, offlineUuid.toString(), mcVersion,
            gameDirPath, assetsDirPath, assetId, nativesDir.getAbsolutePath(), fullClasspath, vanillaData);

        List<VersionData> launchProfiles = new ArrayList<>();
        launchProfiles.add(vanillaData);
        if (isFabric && launchData != null && launchData != vanillaData) launchProfiles.add(launchData);
        List<String> profileJvmArguments = collectProfileArguments(launchProfiles, true, placeholders);
        List<String> gameArguments = collectProfileArguments(launchProfiles, false, placeholders);
        boolean hasProfileArguments = hasProfileArguments(launchProfiles);
        if (!hasProfileArguments && (isModern || isFabric)) {
            gameArguments = createFallbackGameArguments(username, mcVersion, gameDirPath, assetsDirPath, assetId, offlineUuid);
        }
        gameArguments = removeEmptyGameOptionPairs(gameArguments);

        // --- 4. СБОРКА КОМАНДЫ JVM ---
        List<String> cmd = new ArrayList<>();
        cmd.add(javaExec);
        cmd.add(memory.xmxArgument);
        cmd.add("-Xms" + Math.min(512L, memory.megabytes) + "M");

        String nativesPath = nativesDir.getAbsolutePath();
        // Нормализуем путь к нативам для Windows - старые версии требуют backslashes
        if (isWindows) {
            nativesPath = nativesPath.replace("/", "\\");
        }
        String userDir = instanceDir.getAbsolutePath();
        boolean legacyUserHomeReady = false;
        File legacyUserHomeDir = null;
        if (isWindows) {
            userDir = userDir.replace("/", "\\");
        }
        if (!isModern) {
            legacyUserHomeReady = prepareLegacyUserHome(instanceDir, isWindows);
            legacyUserHomeDir = getLegacyHomeDir(instanceDir);
        }

        List<String> normalizedJvmArguments = normalizeJvmArguments(profileJvmArguments);
        if (!isWindows) cmd.add("-Dorg.lwjgl.system.allocator=system");
        cmd.add("-Dfile.encoding=UTF-8");
        cmd.add("-Duser.dir=" + userDir);
        if (!isModern && legacyUserHomeReady && legacyUserHomeDir != null) {
            String userHome = legacyUserHomeDir.getAbsolutePath();
            if (isWindows) userHome = userHome.replace("/", "\\");
            cmd.add("-Duser.home=" + userHome);
        }
        cmd.add("-Dlog4j2.formatMsgNoLookups=true");
        cmd.addAll(normalizedJvmArguments);

        // Always normalize to exactly one classpath pair and one java.library.path property.
        if (normalizedJvmArguments.stream().noneMatch(arg -> arg.startsWith("-Djava.library.path="))) {
            cmd.add("-Djava.library.path=" + nativesPath);
        }
        if (!isModern && launchJavaMajor == 8) {
            cmd.add("-Djava.util.Arrays.useLegacyMergeSort=true");
        }
        cmd.add("-cp");
        cmd.add(String.join(File.pathSeparator, fullClasspath));
        cmd.add(mainClass);

        cmd.addAll(gameArguments);

        boolean usedJava8ClasspathEnvironment = false;
        if (isWindows) {
            int commandLength = 0;
            for (String arg : cmd) commandLength += arg.length();
            commandLength += Math.max(0, cmd.size() - 1);
            if (commandLength > 30000) {
                int classpathIndex = cmd.indexOf("-cp");
                if (classpathIndex >= 0 && classpathIndex + 1 < cmd.size()) {
                    if (launchJavaMajor >= 9) {
                        try {
                            File launchArgs = new File(instanceDir, "launch.args");
                            List<String> argFileEntries = new ArrayList<>(cmd.subList(1, classpathIndex + 2));
                            StringBuilder argFile = new StringBuilder();
                            for (String arg : argFileEntries) {
                                argFile.append(arg == null ? "\"\"" :
                                        (arg.indexOf(' ') >= 0 || arg.indexOf('\t') >= 0 || arg.indexOf('\\') >= 0
                                                ? "\"" + arg.replace("\\", "\\\\") + "\"" : arg)).append(System.lineSeparator());
                            }
                            Files.writeString(launchArgs.toPath(), argFile.toString(), StandardCharsets.UTF_8);
                            List<String> shortCmd = new ArrayList<>();
                            shortCmd.add(javaExec);
                            shortCmd.add("@" + launchArgs.getAbsolutePath());
                            shortCmd.add(mainClass);
                            shortCmd.addAll(gameArguments);
                            cmd.clear();
                            cmd.addAll(shortCmd);
                            LogService.info("[GameLauncher] Windows: длинная команда, JVM-аргументы и classpath записаны в launch.args (Java " + launchJavaMajor + ")");
                        } catch (IOException error) {
                            throw new Exception("Не удалось создать launch.args для длинной команды Windows", error);
                        }
                    } else {
                        List<String> shortCmd = new ArrayList<>();
                        shortCmd.add(cmd.get(0));
                        shortCmd.addAll(cmd.subList(1, classpathIndex));
                        shortCmd.add(mainClass);
                        shortCmd.addAll(gameArguments);
                        cmd.clear();
                        cmd.addAll(shortCmd);
                        LogService.info("[GameLauncher] Windows: длинная команда, classpath передан через переменную CLASSPATH (Java 8)");
                        usedJava8ClasspathEnvironment = true;
                    }
                }
            }
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(instanceDir);
        if (isWindows && !isModern && legacyUserHomeReady) {
            String appData = getLegacyHomeDir(instanceDir).getAbsolutePath().replace("/", "\\");
            pb.environment().put("APPDATA", appData);
        }
        if (usedJava8ClasspathEnvironment) {
            pb.environment().put("CLASSPATH", String.join(File.pathSeparator, fullClasspath));
        }
        // объединяем stderr и stdout, чтобы не терять native-errors
        pb.redirectErrorStream(true);

        // Логирование команды запуска
        LogService.info("[GameLauncher] ═══════════════════════════════════════════════════════");
        LogService.info("[GameLauncher] 📋 КОМАНДА ЗАПУСКА:");
        for (int i = 0; i < cmd.size(); i++) {
            if ("-cp".equals(cmd.get(i)) && i + 1 < cmd.size()) {
                LogService.info("[GameLauncher]   [" + i + "] -cp");
                LogService.info("[GameLauncher]   Classpath: " + fullClasspath.size() + " элементов");
                i++;
            } else {
                LogService.info("[GameLauncher]   [" + i + "] " + cmd.get(i));
            }
        }
        LogService.info("[GameLauncher] ═══════════════════════════════════════════════════════");

        // Не печатаем длинный classpath; отсутствующие элементы перечисляем отдельно.
        for (String cp : fullClasspath) {
            File cpFile = new File(cp);
            if (!cpFile.exists()) {
                LogService.error("[GameLauncher] Отсутствует файл classpath: " + cp);
            }
        }

        // Логирование переменных окружения
        LogService.info("[GameLauncher] 🔧 ПЕРЕМЕННЫЕ ОКРУЖЕНИЯ:");
        LogService.info("[GameLauncher]   Java версия: " + System.getProperty("java.version"));
        LogService.info("[GameLauncher]   Java путь: " + System.getProperty("java.home"));
        LogService.info("[GameLauncher]   ОС: " + System.getProperty("os.name"));
        LogService.info("[GameLauncher]   Архитектура: " + System.getProperty("os.arch"));


        // Диагностика отключена - все ошибки будут видны в выводе процесса
        // Убрали: pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        // Убрали: pb.redirectError(ProcessBuilder.Redirect.INHERIT);

        // Формируем переменные окружения для Unix-подобных систем
        if (!System.getProperty("os.name").toLowerCase().contains("win")) {
            boolean isMac = System.getProperty("os.name").toLowerCase().contains("mac");
            String libEnvKey = isMac ? "DYLD_LIBRARY_PATH" : "LD_LIBRARY_PATH";

            String inheritedLibPath = System.getenv(libEnvKey);
            String fullLibs = nativesPath;
            if (inheritedLibPath != null && !inheritedLibPath.trim().isEmpty()) {
                fullLibs += File.pathSeparator + inheritedLibPath;
            }
            pb.environment().put(libEnvKey, fullLibs);
            LogService.info("[GameLauncher] 📦 " + libEnvKey + ": " + fullLibs);

            String alsDrivers = ConfigManager.getInstance().getStringSetting("alsoft_drivers", "").trim();
            if (!alsDrivers.isEmpty()) {
                pb.environment().put("ALSOFT_DRIVERS", alsDrivers);
                LogService.info("[GameLauncher] 🔊 ALSOFT_DRIVERS: " + alsDrivers);
            }
            String mesaOverride = ConfigManager.getInstance().getStringSetting("mesa_gl_override", "").trim();
            if (!mesaOverride.isEmpty()) {
                pb.environment().put("MESA_GL_VERSION_OVERRIDE", mesaOverride);
                LogService.info("[GameLauncher] 🎮 MESA_GL_VERSION_OVERRIDE: " + mesaOverride);
            }
        }

        if (listener != null) listener.onProgress("Игра запускается!", 100, 100, 0);
        LogService.info("[GameLauncher] ═══════════════════════════════════════════════════════");
        LogService.info("[Launcher] Запуск игры...");
        LogService.info("[GameLauncher] ═══════════════════════════════════════════════════════");
        
        // Ensure default icons exist in the instance directory to avoid ImageIO errors
        try {
            ensureInstanceIcons(instanceDir);
        } catch (Exception e) {
            LogService.warn("[GameLauncher] Не удалось подготовить иконки инстанса: " + e.getMessage());
        }

        try {
            if (installContext.isCancelled() || Thread.currentThread().isInterrupted()) {
                throw new java.util.concurrent.CancellationException("Запуск отменён");
            }
            Process gameProcess = pb.start();
            
            LogService.info("[GameLauncher] ✅ Процесс Java запущен успешно (PID: " + gameProcess.pid() + ")");
            
            // Увеличиваем счетчик запусков
            updateLaunchStats(instanceName);
            
            // Создаём потоки для захвата вывода процесса с именами
            Thread stdoutReader = new Thread(() -> {
                try (java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(gameProcess.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null && !Thread.currentThread().isInterrupted()) {
                        LogService.info("[GAME] " + line);
                        gameOutputListener.accept(line);
                        synchronized (incompatibilityDetails) {
                            if (line.toLowerCase(java.util.Locale.ROOT).contains("incompatible mods found")
                                    || line.toLowerCase(java.util.Locale.ROOT).contains("requires fabric-api")) {
                                if (incompatibilityDetails.length() < 4000) incompatibilityDetails.append(line).append('\n');
                            }
                        }
                    }
                } catch (Exception e) {
                    if (!Thread.currentThread().isInterrupted()) {
                        LogService.error("[GameLauncher] Ошибка чтения stdout: " + e.getMessage());
                    }
                }
            }, "GameStdout-Reader");
            
            
            stdoutReader.setDaemon(true);
            stdoutReader.setUncaughtExceptionHandler((t, ex) -> LogService.error("[GameLauncher] Необработанное исключение в " + t.getName() + ": " + ex.getMessage(), ex));
            stdoutReader.start();
            
            // Отслеживаем время игры
            long startTime = System.nanoTime();
            Thread playtimeTracker = new Thread(() -> {
                try {
                    gameProcess.waitFor();
                    long playtimeSeconds = (System.nanoTime() - startTime) / 1_000_000_000L;
                    updatePlaytime(instanceName, playtimeSeconds);
                    LogService.info("[GameLauncher] ✅ Время игры успешно сохранено: " + playtimeSeconds + " секунд");
                } catch (InterruptedException e) {
                    LogService.error("[GameLauncher] Ошибка отслеживания времени: " + e.getMessage());
                    Thread.currentThread().interrupt();
                }
            }, "PlaytimeTracker-Thread");
            playtimeTracker.setDaemon(false); // НЕ daemon, чтобы успеть сохранить
            playtimeTracker.setUncaughtExceptionHandler((t, ex) -> LogService.error("[GameLauncher] Ошибка трекера времени: " + ex.getMessage(), ex));
            playtimeTracker.start();
            
            return gameProcess;
        } catch (IOException e) {
            // CreateProcess error=193 - файл не является приложением Win32
            if (e.getMessage() != null && (e.getMessage().contains("CreateProcess error=193") || 
                                          e.getMessage().contains("cannot run program"))) {
                LogService.error("[GameLauncher] ❌ ОШИБКА ЗАПУСКА (CreateProcess error=193)");
                LogService.error("[GameLauncher] Java путь: " + javaExec);
                LogService.error("[GameLauncher] ОС: " + System.getProperty("os.name"));
                LogService.error("[GameLauncher] Архитектура: " + System.getProperty("os.arch"));
                LogService.error("[GameLauncher] ");
                LogService.error("[GameLauncher] РЕШЕНИЕ:");
                LogService.error("[GameLauncher] 1. Проверьте, что Java существует по пути: " + javaExec);
                LogService.error("[GameLauncher] 2. Если путь содержит пробелы (например 'java 8'), это нормально - ProcessBuilder правильно их обработает");
                LogService.error("[GameLauncher] 3. На Windows может быть проблема с разрядностью Java (32-бит вместо 64-бит)");
                LogService.error("[GameLauncher] 4. Убедитесь, что это Windows исполняемый файл (java.exe), а не Linux версия");
                LogService.error("[GameLauncher] ");
                LogService.error("[GameLauncher] Причина: " + e.getMessage());
            } else {
                LogService.error("[GameLauncher] ⚠️ КРИТИЧЕСКАЯ ОШИБКА ЗАПУСКА ИГРЫ: " + e.getMessage(), e);
            }
            throw e;
        } catch (Exception e) {
            LogService.error("[GameLauncher] ⚠️ КРИТИЧЕСКАЯ ОШИБКА ЗАПУСКА ИГРЫ: " + e.getMessage(), e);
            throw e;
        }
    }

    // Ensure instance has icons expected by Minecraft launcher (icons/icon_16x16.png etc.)
    private void ensureInstanceIcons(File instanceDir) {
        try {
            File iconsDir = new File(instanceDir, "icons");
            if (!iconsDir.exists()) iconsDir.mkdirs();

            copyResourceIfMissing("/icons/icon_16x16.png", new File(iconsDir, "icon_16x16.png"));
            copyResourceIfMissing("/icons/icon_32x32.png", new File(iconsDir, "icon_32x32.png"));
            // Also provide blocks fallback which some older versions may try to load
            copyResourceIfMissing("/icons/blocks/standart.png", new File(iconsDir, "standart.png"));
        } catch (Exception e) {
            LogService.error("[GameLauncher] Ошибка при создании иконок инстанса: " + e.getMessage());
        }
    }

    private void copyResourceIfMissing(String resourcePath, File targetFile) {
        try {
            if (targetFile.exists()) return;
            java.net.URL res = getClass().getResource(resourcePath);
            if (res == null) return; // nothing to copy
            try (java.io.InputStream is = getClass().getResourceAsStream(resourcePath)) {
                if (is == null) return;
                java.nio.file.Files.copy(is, targetFile.toPath());
                LogService.info("[GameLauncher] Скопирован ресурс " + resourcePath + " -> " + targetFile.getAbsolutePath());
            }
        } catch (Exception e) {
            LogService.warn("[GameLauncher] Не удалось скопировать ресурс " + resourcePath + ": " + e.getMessage());
        }
    }
        private void fixNativesPermissions(File nativesDir) {
            if (nativesDir == null || !nativesDir.exists()) return;
            
            boolean isWindowsOS = System.getProperty("os.name").toLowerCase().contains("win");
            
            File[] files = nativesDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    try {
                        if (isWindowsOS) {
                            // На Windows достаточно убедиться, что файл читаемый
                            if (!f.canRead()) f.setReadable(true, false);
                        } else {
                            // На Linux/Mac нужны права на исполнение для .so файлов
                            if (f.getName().endsWith(".so") || f.getName().endsWith(".dylib")) {
                                f.setExecutable(true, false);
                                f.setReadable(true, false);
                            }
                        }
                    } catch (Exception e) {
                        LogService.warn("[GameLauncher] Не удалось установить права для " + f.getName() + ": " + e.getMessage());
                    }
                }
            }
        }
        
        /**
         * Валидирует и нормализует путь к Java (Windows/Unix-совместимый)
         * ВАЖНО: Для Windows используем backslashes, для Unix - forward slashes
         */
        private void verifyAndMarkExistingJava(File javaBin, File marker, int version) throws Exception {
            try {
                JavaService.verifyJavaBinary(javaBin, version);
                if (!marker.isFile()) {
                    Files.write(marker.toPath(), new byte[0]);
                    LogService.info("[GameLauncher] Создан маркер для существующей Java " + version);
                }
            } catch (IOException error) {
                Files.deleteIfExists(marker.toPath());
                throw new IOException("Не удалось установить Java " + version + ": " + error.getMessage(), error);
            }
        }

        private String validateAndNormalizeJavaPath(String javaPath, boolean isWindows) throws Exception {
            if (javaPath == null || javaPath.isEmpty()) {
                throw new Exception("Путь к Java пуст");
            }
            
            // Нормализуем путь в зависимости от ОС
            String normalizedPath = javaPath;
            if (isWindows) {
                // На Windows заменяем forward slashes на backslashes для совместимости со старыми версиями
                normalizedPath = javaPath.replace("/", "\\");
            } else {
                // На Unix заменяем backslashes на forward slashes
                normalizedPath = javaPath.replace("\\", "/");
            }
            
            File javaFile = new File(normalizedPath);
            
            // Если файл не существует, может быть указана команда без пути
            if (!javaFile.exists()) {
                String command = isWindows ? "java.exe" : "java";
                if (javaPath.equals(command) || normalizedPath.equals(command)) {
                    LogService.info("[GameLauncher] Будет использована Java из PATH");
                    return normalizedPath;
                }
                throw new Exception("Файл Java не найден: " + normalizedPath);
            }
            
            if (!javaFile.isFile() || !javaFile.canExecute()) {
                throw new Exception("Java существует, но не исполняемый или это директория: " + normalizedPath);
            }
            
            String absolutePath = javaFile.getAbsolutePath();
            // Нормализуем финальный путь
            if (isWindows) {
                absolutePath = absolutePath.replace("/", "\\");
            }
            
            LogService.info("[GameLauncher] ✓ Java валидна: " + absolutePath + " (" + javaFile.length() + " bytes)");
            return absolutePath;
        }


    private String determineMainClass(String version, VersionData data, VersionData vanillaData, boolean isFabric) {
            if (isFabric && data != null && data.mainClass != null && !data.mainClass.isEmpty()) return data.mainClass;
            if (vanillaData != null && vanillaData.mainClass != null && !vanillaData.mainClass.isEmpty()) return vanillaData.mainClass;
            if (data != null && data.mainClass != null && !data.mainClass.isEmpty()) return data.mainClass;
            if (isModernVersion(version)) return "net.minecraft.client.main.Main";
            return "net.minecraft.client.Minecraft";
        }

    private List<String> mergeFabricClasspath(List<String> vanillaClasspath, List<String> fabricLibraries) {
        List<String> merged = new ArrayList<>();
        Map<String, Integer> keyIndexes = new java.util.LinkedHashMap<>();
        for (String path : vanillaClasspath) {
            String key = libraryKey(path);
            if (key != null && keyIndexes.containsKey(key)) continue;
            if (key != null) keyIndexes.put(key, merged.size());
            merged.add(path);
        }

        for (String fabricPath : fabricLibraries) {
            String key = libraryKey(fabricPath);
            if (key == null) {
                merged.add(fabricPath);
                continue;
            }
            Integer existingIndex = keyIndexes.get(key);
            if (existingIndex != null) {
                merged.set(existingIndex, fabricPath);
            } else {
                keyIndexes.put(key, merged.size());
                merged.add(fabricPath);
            }
        }
        return merged;
    }

    private String libraryKey(String absolutePath) {
        if (absolutePath == null) return null;
        String normalized = absolutePath.replace('\\', '/');
        int libraryMarker = normalized.lastIndexOf("/libraries/");
        if (libraryMarker < 0) return null; // Keep client jar in its original position.
        String relative = normalized.substring(libraryMarker + "/libraries/".length());
        String[] parts = relative.split("/");
        if (parts.length < 4) return null;
        String filename = parts[parts.length - 1];
        String artifact = parts[parts.length - 3];
        String version = parts[parts.length - 2];
        String baseName = artifact + "-" + version;
        String prefix = baseName + "-";
        if (!filename.startsWith(baseName) || !filename.endsWith(".jar")) return null;
        String classifier = filename.equals(baseName + ".jar") ? "" :
                (filename.startsWith(prefix) ? filename.substring(prefix.length(), filename.length() - 4) : null);
        if (classifier == null) return null;
        StringBuilder group = new StringBuilder();
        for (int i = 0; i < parts.length - 3; i++) {
            if (group.length() > 0) group.append('.');
            group.append(parts[i]);
        }
        return group + ":" + artifact + (classifier.isEmpty() ? "" : ":" + classifier);
    }

        private boolean isModernVersion(String version) {
            if (version == null || version.isEmpty()) return true;
            if (version.startsWith("a") || version.startsWith("b") || version.startsWith("c") || version.contains("inf-")) return false;
            try {
                String clean = version.replaceAll("[^0-9.]", "");
                if (clean.isEmpty()) return true; // Если не удалось распарсить, считаем современной
                String[] parts = clean.split("\\.");
                if (parts.length >= 2) {
                    try {
                        int majorVer = Integer.parseInt(parts[0]);
                        int minorVer = Integer.parseInt(parts[1]);
                        return majorVer > 1 || minorVer >= 6; // 1.6+ это modern
                    } catch (NumberFormatException e) {
                        return true;
                    }
                }
            } catch (Exception e) {
                LogService.warn("[GameLauncher] Не удалось определить версию " + version + ": " + e.getMessage());
            }
            return true;
        }

        private void updateLaunchStats(String instanceName) {
            if (instanceName == null || instanceName.isEmpty()) return;
            
            try {
                File instanceDir = new File(workDir, "instances" + File.separator + instanceName);
                File configFile = new File(instanceDir, "instance.json");
                
                if (!configFile.exists()) {
                    LogService.warn("[GameLauncher] Конфиг инстанса не найден, статистика не обновлена");
                    return;
                }
                
                String content = Files.readString(configFile.toPath());
                JsonObject json = gson.fromJson(content, JsonObject.class);
                
                // Увеличиваем счётчик запусков
                int launches = json.has("launches") ? json.get("launches").getAsInt() : 0;
                json.addProperty("launches", launches + 1);
                json.addProperty("last_launch", java.time.LocalDateTime.now().toString());
                
                // Сохраняем обновленный конфиг
                Files.writeString(configFile.toPath(), gson.toJson(json));
                LogService.info("[GameLauncher] 📊 Обновлена статистика запусков для " + instanceName + ": " + (launches + 1));
            } catch (Exception e) {
                LogService.error("[GameLauncher] Ошибка обновления статистики запусков: " + e.getMessage(), e);
            }
        }

        private Map<String, String> createArgumentPlaceholders(String username, String offlineUuid, String mcVersion,
                                                               String gameDir, String assetsDir, String assetId,
                                                               String nativesDirectory, List<String> classpath,
                                                               VersionData versionData) {
            String normalizedNatives = System.getProperty("os.name", "").toLowerCase().contains("win")
                    ? nativesDirectory.replace("/", "\\") : nativesDirectory;
            String classpathValue = String.join(File.pathSeparator, classpath);
            String versionType = versionData != null && versionData.type != null && !versionData.type.isEmpty()
                    ? versionData.type : "release";
            Map<String, String> values = new java.util.HashMap<>();
            values.put("auth_player_name", username);
            values.put("auth_uuid", offlineUuid);
            values.put("auth_access_token", "offline");
            values.put("auth_session", "token:offline:" + offlineUuid);
            values.put("user_type", "mojang");
            values.put("user_properties", "{}");
            values.put("version_name", mcVersion);
            values.put("version_type", versionType);
            values.put("game_directory", gameDir);
            values.put("assets_root", assetsDir);
            values.put("game_assets", assetsDir);
            values.put("assets_index_name", assetId);
            values.put("natives_directory", normalizedNatives);
            values.put("library_directory", new File(workDir, "libraries").getAbsolutePath());
            values.put("classpath", classpathValue);
            values.put("classpath_separator", File.pathSeparator);
            values.put("launcher_name", "DanKertCraft");
            values.put("launcher_version", "1.0");
            values.put("clientid", "");
            values.put("auth_xuid", "");
            values.put("resolution_width", "");
            values.put("resolution_height", "");
            return values;
        }

        private boolean hasProfileArguments(List<VersionData> profiles) {
            for (VersionData profile : profiles) {
                if (profile == null) continue;
                if (profile.arguments != null) return true;
                if (profile.minecraftArguments != null && !profile.minecraftArguments.trim().isEmpty()) return true;
            }
            return false;
        }

        private List<String> collectProfileArguments(List<VersionData> profiles, boolean jvm,
                                                     Map<String, String> placeholders) {
            List<String> collected = new ArrayList<>();
            for (VersionData profile : profiles) {
                if (profile == null) continue;
                if (profile.arguments != null) {
                    List<Object> source = jvm ? profile.arguments.jvm : profile.arguments.game;
                    if (source != null) {
                        for (Object value : source) {
                            appendArgumentValue(collected, value, placeholders);
                        }
                    }
                } else if (!jvm && profile.minecraftArguments != null && !profile.minecraftArguments.trim().isEmpty()) {
                    for (String argument : profile.minecraftArguments.trim().split("\\s+")) {
                        addResolvedArgument(collected, argument, placeholders);
                    }
                }
            }
            return collected;
        }

        private void appendArgumentValue(List<String> result, Object rawValue, Map<String, String> placeholders) {
            JsonElement value = gson.toJsonTree(rawValue);
            if (value == null || value.isJsonNull()) return;
            if (value.isJsonPrimitive()) {
                addResolvedArgument(result, value.getAsString(), placeholders);
                return;
            }
            if (!value.isJsonObject()) return;
            JsonObject conditional = value.getAsJsonObject();
            if (!matchesArgumentRules(conditional.getAsJsonArray("rules"))) return;
            JsonElement conditionalValue = conditional.get("value");
            if (conditionalValue == null || conditionalValue.isJsonNull()) return;
            if (conditionalValue.isJsonArray()) {
                JsonArray values = conditionalValue.getAsJsonArray();
                for (JsonElement element : values) {
                    if (element.isJsonPrimitive()) addResolvedArgument(result, element.getAsString(), placeholders);
                }
            } else if (conditionalValue.isJsonPrimitive()) {
                addResolvedArgument(result, conditionalValue.getAsString(), placeholders);
            }
        }

        private boolean matchesArgumentRules(JsonArray rules) {
            if (rules == null) return true;
            boolean allowed = false;
            for (JsonElement element : rules) {
                if (!element.isJsonObject()) continue;
                JsonObject rule = element.getAsJsonObject();
                if (!matchesArgumentRule(rule)) continue;
                allowed = "allow".equalsIgnoreCase(getJsonString(rule, "action", "disallow"));
            }
            return allowed;
        }

        private boolean matchesArgumentRule(JsonObject rule) {
            JsonElement osElement = rule.get("os");
            if (osElement != null && osElement.isJsonObject()) {
                JsonObject os = osElement.getAsJsonObject();
                String expectedName = getJsonString(os, "name", null);
                if (expectedName != null && !expectedName.equalsIgnoreCase(getCurrentOsFamily())) return false;
                String expectedArch = getJsonString(os, "arch", null);
                if (expectedArch != null && !matchesArchitecture(expectedArch)) return false;
            }
            JsonElement featuresElement = rule.get("features");
            if (featuresElement != null && featuresElement.isJsonObject()) {
                for (Map.Entry<String, JsonElement> feature : featuresElement.getAsJsonObject().entrySet()) {
                    // Все поддерживаемые launcher features из профилей по умолчанию равны false.
                    if (feature.getValue().isJsonPrimitive() && feature.getValue().getAsBoolean()) return false;
                }
            }
            return true;
        }

        private boolean matchesArchitecture(String expression) {
            String arch = System.getProperty("os.arch", "");
            String normalized = arch.toLowerCase();
            try {
                return Pattern.matches(expression, arch)
                        || Pattern.matches(expression, normalized)
                        || (normalized.equals("amd64") && Pattern.matches(expression, "x86_64"))
                    || (normalized.equals("x86_64") && Pattern.matches(expression, "amd64"))
                    || ((normalized.equals("arm64") || normalized.equals("aarch64"))
                    && (Pattern.matches(expression, "arm64") || Pattern.matches(expression, "aarch64")));
            } catch (RuntimeException ignored) {
                return expression.equalsIgnoreCase(arch);
            }
        }

        private String getJsonString(JsonObject object, String key, String defaultValue) {
            JsonElement value = object.get(key);
            return value != null && value.isJsonPrimitive() ? value.getAsString() : defaultValue;
        }

        private void addResolvedArgument(List<String> result, String argument, Map<String, String> placeholders) {
            Matcher matcher = Pattern.compile("\\$\\{([^}]+)}").matcher(argument);
            StringBuffer resolved = new StringBuffer();
            while (matcher.find()) {
                String replacement = placeholders.getOrDefault(matcher.group(1), "");
                matcher.appendReplacement(resolved, Matcher.quoteReplacement(replacement));
            }
            matcher.appendTail(resolved);
            result.add(resolved.toString());
        }

        private List<String> normalizeJvmArguments(List<String> profileArguments) {
            List<String> normalized = new ArrayList<>();
            for (int i = 0; i < profileArguments.size(); i++) {
                String argument = profileArguments.get(i);
                if ("-cp".equals(argument) || "-classpath".equals(argument)) {
                    if (i + 1 < profileArguments.size()) i++;
                    continue;
                }
                if (argument.startsWith("-Djava.library.path=")) continue;
                normalized.add(argument);
            }
            // Arguments may contain unresolved variables only if supplied by an unexpected structure;
            // fail closed by removing any remaining placeholder markers before ProcessBuilder.
            for (int i = 0; i < normalized.size(); i++) {
                normalized.set(i, normalized.get(i).replaceAll("\\$\\{[^}]*}", ""));
            }
            return normalized;
        }

        private List<String> createFallbackGameArguments(String username, String mcVersion, String gameDir,
                                                          String assetsDir, String assetId, UUID offlineUuid) {
            List<String> arguments = new ArrayList<>();
            arguments.add("--username"); arguments.add(username);
            arguments.add("--version"); arguments.add(mcVersion);
            arguments.add("--gameDir"); arguments.add(gameDir);
            arguments.add("--assetsDir"); arguments.add(assetsDir);
            arguments.add("--assetIndex"); arguments.add(assetId);
            arguments.add("--uuid"); arguments.add(offlineUuid.toString());
            arguments.add("--accessToken"); arguments.add("offline");
            arguments.add("--userType"); arguments.add("mojang");
            arguments.add("--userProperties"); arguments.add("{}");
            return arguments;
        }

        private void updatePlaytime(String instanceName, long sessionSeconds) {
            if (instanceName == null || instanceName.isEmpty() || sessionSeconds < 0) return;
            
            try {
                File instanceDir = new File(workDir, "instances" + File.separator + instanceName);
                File configFile = new File(instanceDir, "instance.json");
                
                if (!configFile.exists()) {
                    LogService.warn("[GameLauncher] Конфиг инстанса не найден, время игры не сохранено");
                    return;
                }
                
                String content = Files.readString(configFile.toPath());
                JsonObject json = gson.fromJson(content, JsonObject.class);
                
                // Новое поле хранит секунды; для старых конфигов мигрируем минуты без потерь.
                long currentSeconds = json.has("playtimeSeconds")
                        ? json.get("playtimeSeconds").getAsLong()
                        : (json.has("playtime_minutes") ? json.get("playtime_minutes").getAsLong() * 60L : 0L);
                long totalSeconds;
                try {
                    totalSeconds = Math.addExact(Math.max(0L, currentSeconds), sessionSeconds);
                } catch (ArithmeticException overflow) {
                    totalSeconds = Long.MAX_VALUE;
                }
                long totalMinutes = totalSeconds / 60L;

                json.addProperty("playtimeSeconds", totalSeconds);
                json.addProperty("playtime_minutes", totalMinutes);
                
                // Также сохраняем в формате "X ч Y м" для отображения
                long hours = totalMinutes / 60;
                long minutes = totalMinutes % 60;
                String playtimeDisplay = hours + " ч " + minutes + " м";
                json.addProperty("playtime", playtimeDisplay);
                json.addProperty("playtime_updated", java.time.LocalDateTime.now().toString());
                
                // Сохраняем обновленный конфиг
                Files.writeString(configFile.toPath(), gson.toJson(json));
                LogService.info("[GameLauncher] 📊 Обновлено время игры для " + instanceName + ": " + totalSeconds + " секунд (" + playtimeDisplay + ")");
            } catch (Exception e) {
                LogService.error("[GameLauncher] Ошибка обновления времени игры: " + e.getMessage(), e);
            }
        }
    
        private List<String> removeEmptyGameOptionPairs(List<String> arguments) {
            List<String> filtered = new ArrayList<>();
            for (int i = 0; i < arguments.size(); i++) {
                String argument = arguments.get(i);
                if (argument != null && argument.startsWith("--")
                        && i + 1 < arguments.size()
                        && arguments.get(i + 1) != null
                        && arguments.get(i + 1).isEmpty()) {
                    i++;
                    continue;
                }
                if (argument != null) filtered.add(argument);
            }
            return filtered;
        }

        private void checkExplicitJavaSelection(String mcVersion, VersionData versionData,
                                                int selectedJavaVersion) throws Exception {
            if (selectedJavaVersion <= 0) return;

            int requiredJavaVersion = 0;
            try {
                requiredJavaVersion = MinecraftInstaller.getInstance(workDir)
                        .getRequiredJavaVersion(mcVersion, versionData);
            } catch (Exception versionCheckError) {
                LogService.warn("[GameLauncher] Не удалось определить требуемую Java для явно выбранной Java; "
                        + "запуск продолжится без проверки: " + versionCheckError.getMessage());
            }

            int effectiveSelectedJavaVersion = selectedJavaVersion == 16 ? 17 : selectedJavaVersion;
            if (requiredJavaVersion > 0 && effectiveSelectedJavaVersion < requiredJavaVersion) {
                throw new Exception("Нужна Java " + requiredJavaVersion + ", выбрана Java "
                        + selectedJavaVersion + ". Выберите Auto или Java " + requiredJavaVersion);
            }
        }
}