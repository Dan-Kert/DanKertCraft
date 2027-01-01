package md.dankert.dankertcraft;

import javafx.application.Application;
import md.dankert.dankertcraft.ui.LauncherUI;
import md.dankert.dankertcraft.utils.LogService;
import md.dankert.dankertcraft.utils.SystemContext;
import md.dankert.dankertcraft.utils.GlobalExceptionHandler;
import java.io.File;

public class Main {
    public static void main(String[] args) {
        try {
            String logsDir = SystemContext.getWorkingDirectory() + File.separator + "logs";
            new File(logsDir).mkdirs();
            
            String logFile = logsDir + File.separator + "launcher_" + 
                    java.time.LocalDate.now() + ".log";
            
            LogService.enableFileLogging(logFile);
            LogService.setMinimumLevel(LogService.Level.DEBUG);

            GlobalExceptionHandler.install();
            
            LogService.info("[Main] DanKertCraft Launcher запущен");
            LogService.info("[Main] Версия: 1.0.0 | ОС: " + System.getProperty("os.name") +
                    " | Java: " + System.getProperty("java.version"));
            LogService.info("[Main] Логи сохраняются в: " + logFile);

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                LogService.info("[Main] DanKertCraft Launcher завершается");
                LogService.flushAndClose();
            }, "ShutdownHook"));
            
        } catch (Exception e) {
            LogService.error("[Main] Ошибка инициализации логирования: " + e.getMessage(), e);
        }
        
        Application.launch(LauncherUI.class, args);
    }
}