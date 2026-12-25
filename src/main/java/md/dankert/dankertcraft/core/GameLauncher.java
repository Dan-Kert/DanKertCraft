package md.dankert.dankertcraft.core;

import com.google.gson.Gson;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GameLauncher {
    private final String workDir;
    private final Gson gson = new Gson();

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

    private VersionData tryReadFastLaunchData(JsonObject config, String mcVersion,
                                             boolean isFabric, MinecraftInstaller installer) throws IOException {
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
        if (data == null || !areLibrariesAvailable(data, installer)) return null;

        if (data.assetIndex != null && data.assetIndex.id != null) {
            File index = new File(workDir, "assets/indexes/" + data.assetIndex.id + ".json");
            if (!index.isFile()) return null;
        }

        if (isFabric) {
            File profileJson = new FabricManager(workDir).getCachedProfilePath(mcVersion);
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

            VersionData.Artifact artifact = library.downloads == null ? null : library.downloads.artifact;
            if (artifact != null) {
                if (artifact.path == null || !new File(workDir, "libraries" + File.separator + artifact.path).isFile()) {
                    return false;
                }
            } else if ((library.natives == null || library.natives.isEmpty())
                    && (library.downloads == null || library.downloads.classifiers == null)) {
                String artifactPath = mavenCoordinatePath(library.name);
                if (artifactPath != null && !new File(workDir, "libraries" + File.separator + artifactPath).isFile()) {
                    return false;
                }
            }

            if (library.natives != null && library.downloads != null && library.downloads.classifiers != null) {
                String osKey = System.getProperty("os.name").toLowerCase().contains("win") ? "windows"
                        : System.getProperty("os.name").toLowerCase().contains("mac") ? "osx" : "linux";
                String classifier = library.natives.get(osKey);
                if (classifier != null) {
                    String arch = System.getProperty("os.arch").contains("64") ? "64" : "32";
                    classifier = classifier.replace("${arch}", arch);
                    VersionData.Artifact nativeArtifact = library.downloads.classifiers.get(classifier);
                    if (nativeArtifact != null && (nativeArtifact.path == null
                            || !new File(workDir, "libraries" + File.separator + nativeArtifact.path).isFile())) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private String mavenCoordinatePath(String coordinate) {
        if (coordinate == null) return null;
        String[] parts = coordinate.split(":");
        if (parts.length < 3) return null;
        String classifier = parts.length > 3 ? "-" + parts[3] : "";
        return parts[0].replace('.', '/') + "/" + parts[1] + "/" + parts[2]
                + "/" + parts[1] + "-" + parts[2] + classifier + ".jar";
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

    // Добавляем возможность принимать ProgressListener, если хотим видеть прогресс запуска
    public Process launch(String instanceName, String ram, String username, ProgressListener listener) throws Exception {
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

        int selectedJavaVersion;
        boolean useSystemJava = javaVersion != null && javaVersion.equalsIgnoreCase("System");
        if (javaVersion != null && !javaVersion.isEmpty()
                && !javaVersion.equalsIgnoreCase("Auto")
                && !useSystemJava) {
            String digits = javaVersion.replaceAll("[^0-9]", "");
            selectedJavaVersion = digits.isEmpty() ? installer.getRequiredJavaVersion(mcVersion) : Integer.parseInt(digits);
        } else {
            selectedJavaVersion = installer.getRequiredJavaVersion(mcVersion);
        }
        boolean forceJava8 = (mcVersion.startsWith("1.0") || mcVersion.startsWith("a")
                || mcVersion.startsWith("b") || mcVersion.startsWith("c"))
                && (javaVersion == null || javaVersion.isEmpty() || javaVersion.equalsIgnoreCase("Auto"));

        VersionData vanillaData = null;
        VersionData launchData = null;
        boolean fastLaunch = false;
        boolean javaMissingForFastLaunch = false;

        if (listener != null) listener.onProgress("Проверка файлов игры", 0, 100, 0);
        if (instanceJson != null) {
            try {
                vanillaData = tryReadFastLaunchData(instanceJson, mcVersion, isFabric, installer);
                if (vanillaData != null) {
                    fastLaunch = true;
                }
            } catch (Exception e) {
                LogService.warn("[GameLauncher] Быстрый запуск недоступен: " + e.getMessage());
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
                File fabricJson = fabric.getCachedProfilePath(mcVersion);
                try (java.io.Reader reader = new java.io.FileReader(fabricJson)) {
                    launchData = gson.fromJson(reader, VersionData.class);
                }
            }
        } else {
            if (javaMissingForFastLaunch) {
                LogService.info("[GameLauncher] Докачка файлов: Java не установлена; выполняется обычная проверка и загрузка недостающих файлов");
            } else {
                LogService.info("[GameLauncher] Докачка файлов: выполняется обычная проверка и загрузка недостающих файлов");
            }
            try {
                vanillaData = installer.prepare(mcVersion, javaVersion, listener);
            } catch (Exception e) {
                LogService.error("[GameLauncher] Не удалось загрузить файлы: " + e.getMessage());
                File jsonFile = new File(workDir, "versions/" + mcVersion + "/" + mcVersion + ".json");
                if (jsonFile.exists()) {
                    try (java.io.Reader reader = new java.io.FileReader(jsonFile)) {
                        vanillaData = gson.fromJson(reader, VersionData.class);
                        LogService.info("[GameLauncher] Используем локальные файлы для " + mcVersion);
                    }
                } else {
                    throw new Exception("Файлы игры не найдены и не удалось загрузить их из интернета");
                }
            }
        }

        String javaExec;
        if (useSystemJava) {
            javaExec = isWindows ? "java.exe" : "java";
            javaExec = validateAndNormalizeJavaPath(javaExec, isWindows);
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
                launchData = fabric.prepare(mcVersion);
            }
            fullClasspath.addAll(installer.getLibrariesPaths(launchData));
        } else {
            launchData = vanillaData;
        }

        if (fullClasspath.size() < 2) {
            String classpathError = "Нельзя запустить Minecraft: неполный classpath (найдено элементов: " + fullClasspath.size() + "). Проверьте скачивание библиотек.";
            LogService.error("[GameLauncher] " + classpathError);
            if (listener != null) listener.onProgress("Ошибка запуска: " + classpathError, 0, 100, 0);
            throw new Exception(classpathError);
        }

        // 3. НАТИВЫ И ИСПРАВЛЕНИЕ ПРАВ
        if (listener != null) listener.onProgress("Распаковка нативов", 90, 100, 0);
        File nativesDir = new File(instanceDir, "natives");
        installer.extractNatives(vanillaData, nativesDir);
        fixNativesPermissions(nativesDir);

        String mainClass = determineMainClass(mcVersion, launchData, isFabric);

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
        cmd.add("-Djava.library.path=" + nativesPath);

        // Не указываем custom yggdrasil environment по умолчанию — это заставляет authlib искать
        // несуществующие сервера

        // Не принудительно задаём имена системных библиотек LWJGL — это может заставить загрузчик брать
        // старые системные .so вместо тех, что в папке natives. Даем LWJGL самому найти нативы в natives/.
        // Для UNIX‑платформ добавляем явную библиотечную папку и allocator.
        if (!isWindows) {
            cmd.add("-Dorg.lwjgl.system.allocator=system");
            cmd.add("-Dorg.lwjgl.librarypath=" + nativesPath);
        }
        cmd.add("-Dfile.encoding=UTF-8");
        
        // Нормализуем user.dir для Windows - используем backslashes для старых версий
        String userDir = instanceDir.getAbsolutePath();
        if (isWindows) {
            userDir = userDir.replace("/", "\\");
        }
        cmd.add("-Duser.dir=" + userDir);
        cmd.add("-Dlog4j2.formatMsgNoLookups=true");

        cmd.add("-cp");
        cmd.add(String.join(File.pathSeparator, fullClasspath));

        cmd.add(mainClass);

        // 7. АРГУМЕНТЫ ИГРЫ
        if (isModern || isFabric) {
            cmd.add("--username"); cmd.add(username);
            cmd.add("--version"); cmd.add(mcVersion);
            
            // Нормализуем пути для аргументов на Windows
            String gameDirPath = instanceDir.getAbsolutePath();
            String assetsDirPath = new File(workDir, "assets").getAbsolutePath();
            if (isWindows) {
                gameDirPath = gameDirPath.replace("/", "\\");
                assetsDirPath = assetsDirPath.replace("/", "\\");
            }
            
            cmd.add("--gameDir"); cmd.add(gameDirPath);
            cmd.add("--assetsDir"); cmd.add(assetsDirPath);

            String assetId = (vanillaData.assetIndex != null) ? vanillaData.assetIndex.id : "legacy";
            cmd.add("--assetIndex"); cmd.add(assetId);
            
            // Для современных версий (например 1.19) передаём структурно корректные offline-значения,
            // чтобы authlib не падал при попытке валидации профиля.
            UUID offlineUuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes(StandardCharsets.UTF_8));
            cmd.add("--uuid"); cmd.add(offlineUuid.toString());
            cmd.add("--accessToken"); cmd.add("offline");
            cmd.add("--userType"); cmd.add("mojang");
            cmd.add("--userProperties"); cmd.add("{}");
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(instanceDir);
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


    private String determineMainClass(String version, VersionData data, boolean isFabric) {
            if (isFabric && data != null && data.mainClass != null) return data.mainClass;
            if (data != null && data.mainClass != null && !data.mainClass.isEmpty()) return data.mainClass;
            if (isModernVersion(version)) return "net.minecraft.client.main.Main";
            return "net.minecraft.client.Minecraft";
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
    }