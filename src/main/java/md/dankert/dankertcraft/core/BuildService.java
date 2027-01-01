package md.dankert.dankertcraft.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import md.dankert.dankertcraft.utils.LogService;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import java.util.zip.ZipFile;

/**
 * BuildService - экспортирует и импортирует сборки в формате .dankertcraft (ZIP)
 * Содержит всю информацию о сборке включая моды, сохранения и конфигурацию
 */
public class BuildService {
    private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    
    public static class BuildConfig {
        public String buildName;
        public String version;
        public String type;
        // раньше хранился абсолютный путь к java.exe, теперь - строка версии ("Java 17", "Auto" и т.п.)
        public String javaPath;
        public int ramGB;
        public String icon;
        public String exportedDate;
        public String exporterVersion = "2.0";
        
        public BuildConfig() {}
        
        public BuildConfig(String buildName, String version, String type, String javaPath, int ramGB, String icon) {
            this.buildName = buildName;
            this.version = version;
            this.type = type;
            this.javaPath = javaPath;
            this.ramGB = ramGB;
            this.icon = icon;
            this.exportedDate = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        }
    }
    
    /**
     * Экспортирует всю сборку в ZIP файл с расширением .dankertcraft
     */
    public static File exportBuildAsZip(String workDir, String instanceName) {
        String configuredPath = md.dankert.dankertcraft.config.ConfigManager.getInstance().getExportPath();
        File exportsDir = configuredPath != null && !configuredPath.isEmpty()
                ? new File(configuredPath)
                : new File(workDir, "exports");
        String fileName = instanceName.replace(" ", "_").replace("-", "_") + "_" + System.currentTimeMillis() + ".dankertcraft";
        return exportBuildAsZip(workDir, instanceName, new File(exportsDir, fileName));
    }

    /** Экспортирует сборку в указанный целевой файл. */
    public static File exportBuildAsZip(String workDir, String instanceName, File exportFile) {
        try {
            File instanceDir = new File(workDir, "instances/" + instanceName);
            File instanceJson = new File(instanceDir, "instance.json");
            
            if (!instanceJson.exists()) {
                LogService.error("[BuildService] Файл конфига сборки не найден: " + instanceJson.getPath());
                return null;
            }
            
            // Читаем конфиг сборки
            JsonObject instanceConfig = JsonParser.parseString(
                Files.readString(instanceJson.toPath())
            ).getAsJsonObject();
            
            // Создаём конфиг для экспорта
            BuildConfig buildConfig = new BuildConfig(
                instanceName,
                instanceConfig.has("version") ? instanceConfig.get("version").getAsString() : "unknown",
                instanceConfig.has("type") ? instanceConfig.get("type").getAsString() : "vanilla",
                instanceConfig.has("javaPath") ? instanceConfig.get("javaPath").getAsString() : "auto",
                instanceConfig.has("ram") ? Integer.parseInt(instanceConfig.get("ram").getAsString()) : 4,
                md.dankert.dankertcraft.utils.InstanceConfigHelper.getIcon(instanceConfig, instanceName)
            );
            
            File parentDir = exportFile.getAbsoluteFile().getParentFile();
            if (parentDir != null) Files.createDirectories(parentDir.toPath());
            
            try (FileOutputStream fos = new FileOutputStream(exportFile);
                 ZipOutputStream zos = new ZipOutputStream(fos)) {
                
                // 1. Добавляем конфиг сборки
                ZipEntry configEntry = new ZipEntry("build.json");
                zos.putNextEntry(configEntry);
                zos.write(gson.toJson(buildConfig).getBytes());
                zos.closeEntry();
                
                // 2. Добавляем конфиг игры
                ZipEntry instanceEntry = new ZipEntry("instance.json");
                zos.putNextEntry(instanceEntry);
                zos.write(Files.readAllBytes(instanceJson.toPath()));
                zos.closeEntry();
                
                // 3. Добавляем сохранения игры
                File savesDir = new File(instanceDir, "saves");
                if (savesDir.exists()) {
                    addDirToZip("saves", savesDir, zos);
                }
                
                // 4. Добавляем моды
                File modsDir = new File(instanceDir, "mods");
                if (modsDir.exists()) {
                    addDirToZip("mods", modsDir, zos);
                }
                
                // 5. Добавляем конфигурацию модов
                File configDir = new File(instanceDir, "config");
                if (configDir.exists()) {
                    addDirToZip("config", configDir, zos);
                }
                
                // 6. Добавляем options.txt (настройки игры)
                File optionsFile = new File(instanceDir, "options.txt");
                if (optionsFile.exists()) {
                    ZipEntry optionsEntry = new ZipEntry("options.txt");
                    zos.putNextEntry(optionsEntry);
                    zos.write(Files.readAllBytes(optionsFile.toPath()));
                    zos.closeEntry();
                }

                // 7. Если у сборки есть кастомная иконка, добавляем её в архив
                if (instanceConfig.has("icon")) {
                    String icon = instanceConfig.get("icon").getAsString();
                    if (icon.startsWith("custom:")) {
                        String icoName = icon.replace("custom:", "");
                        File customIcon = new File(workDir, "custom_icons/" + icoName);
                        if (customIcon.exists()) {
                            ZipEntry iconEntry = new ZipEntry("custom_icons/" + icoName);
                            zos.putNextEntry(iconEntry);
                            zos.write(Files.readAllBytes(customIcon.toPath()));
                            zos.closeEntry();
                        }
                    }
                }
            }
            
            LogService.info("[BuildService] Сборка экспортирована: " + exportFile.getPath());
            return exportFile;
            
        } catch (Exception e) {
            LogService.error("[BuildService] Ошибка при экспорте: " + e.getMessage(), e);
            return null;
        }
    }
    
    /**
     * Импортирует сборку из ZIP файла .dankertcraft
     */
    public static boolean importBuildFromZip(String workDir, File zipFile) {
        Path stagingDir = null;
        try {
            if (!zipFile.exists() || !zipFile.getName().endsWith(".dankertcraft")) {
                LogService.error("[BuildService] Неверный формат файла: " + zipFile.getName());
                return false;
            }

            Path instancesDir = Paths.get(workDir, "instances").toFile().getCanonicalFile().toPath();
            BuildConfig buildConfig = null;
            boolean foundBuildConfig = false;
            try (ZipFile archive = new ZipFile(zipFile)) {
                java.util.Enumeration<? extends ZipEntry> entries = archive.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if ("build.json".equals(entry.getName())) {
                        if (foundBuildConfig || entry.isDirectory()) {
                            LogService.error("[BuildService] Некорректный конфиг сборки в архиве");
                            return false;
                        }
                        try (InputStream input = archive.getInputStream(entry)) {
                            buildConfig = gson.fromJson(new InputStreamReader(input, java.nio.charset.StandardCharsets.UTF_8), BuildConfig.class);
                        }
                        foundBuildConfig = true;
                    }
                }
                if (!foundBuildConfig || buildConfig == null || !isValidBuildName(buildConfig.buildName)) {
                    LogService.error("[BuildService] Не найден или некорректен конфиг сборки в архиве");
                    return false;
                }

                // Проверяем весь архив до создания каталога или записи файлов.
                Path validationRoot = instancesDir.resolve(buildConfig.buildName).normalize();
                Path canonicalValidationRoot = validationRoot.toFile().getCanonicalFile().toPath();
                entries = archive.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    Path entryPath = Path.of(entry.getName());
                    if (entry.getName().isEmpty() || entry.getName().indexOf('\\') >= 0 || entryPath.isAbsolute()) {
                        LogService.error("[BuildService] Небезопасный путь в архиве: " + entry.getName());
                        return false;
                    }
                    Path destination = validationRoot.resolve(entryPath).normalize();
                    Path canonicalDestination = destination.toFile().getCanonicalFile().toPath();
                    if (!destination.startsWith(validationRoot) || !canonicalDestination.startsWith(canonicalValidationRoot)) {
                        LogService.error("[BuildService] Путь выходит за пределы сборки: " + entry.getName());
                        return false;
                    }
                    if (entry.getName().startsWith("custom_icons/")) {
                        Path iconRoot = validationRoot.resolve("custom_icons").normalize();
                        Path canonicalIconRoot = iconRoot.toFile().getCanonicalFile().toPath();
                        Path iconDestination = iconRoot.resolve(entry.getName().substring("custom_icons/".length())).normalize();
                        if (!iconDestination.startsWith(iconRoot)
                                || !iconDestination.toFile().getCanonicalFile().toPath().startsWith(canonicalIconRoot)) {
                            LogService.error("[BuildService] Небезопасный путь пользовательской иконки: " + entry.getName());
                            return false;
                        }
                    }
                }
            }

            String requestedName = buildConfig.buildName;
            String buildName = requestedName;
            File instanceDir = instancesDir.resolve(buildName).toFile();
            int suffix = 2;
            while (Files.exists(instanceDir.toPath())) {
                buildName = requestedName + " (" + suffix++ + ")";
                instanceDir = instancesDir.resolve(buildName).toFile();
            }
            buildConfig.buildName = buildName;

            Files.createDirectories(instancesDir);
            Path tempDir = Paths.get(workDir, "tmp");
            Files.createDirectories(tempDir);
            stagingDir = Files.createTempDirectory(tempDir, "build-import-");

            java.util.List<String> extractedCustomIcons = new java.util.ArrayList<>();
            try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    Path outputPath = stagingDir.resolve(entry.getName()).normalize();
                    if (!outputPath.startsWith(stagingDir)) {
                        throw new IOException("Путь выходит за пределы временной папки: " + entry.getName());
                    }
                    if (entry.isDirectory()) {
                        Files.createDirectories(outputPath);
                    } else {
                        Files.createDirectories(outputPath.getParent());
                        try (OutputStream output = Files.newOutputStream(outputPath)) {
                            zis.transferTo(output);
                        }
                        if (entry.getName().startsWith("custom_icons/")) {
                            extractedCustomIcons.add(entry.getName().substring("custom_icons/".length()));
                        }
                    }
                }
            }

            Files.writeString(stagingDir.resolve("build.json"), gson.toJson(buildConfig), java.nio.charset.StandardCharsets.UTF_8);
            Files.move(stagingDir, instanceDir.toPath());
            stagingDir = null;

            // Перемещаем найденные кастомные иконки в общую папку workDir/custom_icons.
            if (!extractedCustomIcons.isEmpty()) {
                File globalDir = new File(workDir, "custom_icons");
                globalDir.mkdirs();
                Path canonicalGlobalDir = globalDir.getCanonicalFile().toPath();
                for (String iconName : extractedCustomIcons) {
                    File from = new File(instanceDir, "custom_icons/" + iconName);
                    File to = new File(globalDir, iconName);
                    if (!to.getCanonicalFile().toPath().startsWith(canonicalGlobalDir)) {
                        LogService.error("[BuildService] Пропущен небезопасный путь иконки: " + iconName);
                        continue;
                    }
                    try {
                        Files.createDirectories(to.toPath().getParent());
                        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    } catch (Exception ex) {
                        LogService.error("[BuildService] Не удалось переместить иконку: " + ex.getMessage());
                    }
                }
            }

            LogService.info("[BuildService] Сборка импортирована: " + buildName);
            LogService.info("[BuildService] Директория: " + instanceDir.getPath());
            LogService.info("[BuildService] Включены: сохранения, моды, конфигурация");

            // После импорта — пытаемся инициировать загрузку недостающих пакетов в фоне
            try {
                java.io.File configFile = new java.io.File(instanceDir, "instance.json");
                if (configFile.exists()) {
                    String content = java.nio.file.Files.readString(configFile.toPath());
                    com.google.gson.JsonObject json = com.google.gson.JsonParser.parseString(content).getAsJsonObject();
                    String version = json.has("version") ? json.get("version").getAsString() : null;
                    LoaderType loader = LoaderType.fromConfig(json, instanceDir.getName());
                    if (version != null) {
                        final String v = version;
                        final LoaderType importedLoader = loader;
                        final String importedInstanceName = instanceDir.getName();
                        new Thread(() -> {
                            try {
                                MinecraftInstaller installer = MinecraftInstaller.getInstance(workDir);
                                installer.install(v, MinecraftInstaller.InstallType.VANILLA, null);
                                LoaderManager loaderManager = LoaderManagers.forType(importedLoader, workDir);
                                if (loaderManager != null) {
                                    loaderManager.prepare(v, null, importedInstanceName, installer.newContext(null));
                                }
                                LogService.info("[BuildService] Фоновые загрузки пакетов для " + v + " завершены (или инициированы)");
                            } catch (Exception ex) {
                                LogService.error("[BuildService] Ошибка фоновой загрузки пакетов: " + ex.getMessage());
                            }
                        }).start();
                    }
                }
            } catch (Exception ex) {
                LogService.error("[BuildService] Ошибка при запуске фоновой загрузки: " + ex.getMessage());
            }

            return true;
        } catch (Exception e) {
            LogService.error("[BuildService] Ошибка при импорте: " + e.getMessage(), e);
            return false;
        } finally {
            if (stagingDir != null) {
                try (java.util.stream.Stream<Path> paths = Files.walk(stagingDir)) {
                    paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                        try { Files.deleteIfExists(path); } catch (IOException ignored) { }
                    });
                } catch (IOException ignored) { }
            }
        }
    }

    private static boolean isValidBuildName(String buildName) {
        return buildName != null && !buildName.trim().isEmpty()
                && !buildName.contains("/") && !buildName.contains("\\")
                && !buildName.equals(".") && !buildName.equals("..");
    }
    
    /**
     * Добавляет директорию в ZIP архив
     */
    private static void addDirToZip(String dirName, File dir, ZipOutputStream zos) throws IOException {
        if (!dir.isDirectory()) return;
        
        for (File file : dir.listFiles()) {
            String zipPath = dirName + "/" + file.getName();
            
            if (file.isDirectory()) {
                zos.putNextEntry(new ZipEntry(zipPath + "/"));
                zos.closeEntry();
                addDirToZip(zipPath, file, zos);
            } else {
                ZipEntry entry = new ZipEntry(zipPath);
                zos.putNextEntry(entry);
                zos.write(Files.readAllBytes(file.toPath()));
                zos.closeEntry();
            }
        }
    }
}
