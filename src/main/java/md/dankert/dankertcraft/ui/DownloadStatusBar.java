package md.dankert.dankertcraft.ui;

import javafx.application.Platform;
import md.dankert.dankertcraft.utils.LogService;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.util.Duration;
import md.dankert.dankertcraft.utils.SystemContext;
import md.dankert.dankertcraft.utils.LanguageStrings;
import java.io.File;

public class DownloadStatusBar extends HBox {
    private final ProgressBar progressBar = new ProgressBar();
    private final Label titleLabel = new Label();
    
    private String t(String key) {
        return LanguageStrings.get(key);
    }
    private final Label stageLabel = new Label();      // "Загрузка библиотек"
    private final Label filesLabel = new Label();      // "150 / 450"
    private final Label speedLabel = new Label();      // "12.4 MB/s"
    private final Label etaLabel = new Label();        // "ETA: 00:01"
    private final Label percentLabel = new Label("0%");

    private final Button cancelBtn = new Button("✕ Отмена");
    private final Button logBtn = new Button("📋 Лог");
    private final Button retryBtn = new Button();
    private final Button closeErrorBtn = new Button();
    private Runnable retryAction;
    private Runnable closeErrorAction;

    private final TextArea logArea = new TextArea(); // Для терминала
    private Stage logStage;

    public DownloadStatusBar() {
        this.setAlignment(Pos.CENTER_LEFT);
        this.setSpacing(12);
        this.setPadding(new Insets(10, 20, 10, 20));
        // Используем цвет из главного меню для консистентности
        this.setStyle("-fx-background-color: #0d1117; -fx-border-color: #333; -fx-border-width: 1 0 0 0;");
        // КРИТИЧНО: Скрываем полностью при инициализации
        this.setVisible(false);
        this.setManaged(false);

        // Настройка элементов
        progressBar.setPrefWidth(180);
        progressBar.setPrefHeight(12);

        titleLabel.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 13px;");
        stageLabel.setStyle("-fx-text-fill: #aaa; -fx-font-size: 11px;");
        filesLabel.setStyle("-fx-text-fill: #888; -fx-font-size: 11px;");
        speedLabel.setStyle("-fx-text-fill: #27ae60; -fx-font-size: 11px; -fx-font-weight: bold;");
        percentLabel.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-min-width: 45px;");
        etaLabel.setStyle("-fx-text-fill: #999; -fx-font-size: 11px;");
        etaLabel.setVisible(false);
        etaLabel.setManaged(false);

        String btnStyle = "-fx-background-color: #2a5f8d; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 4; -fx-padding: 5 10 5 10; -fx-font-size: 11px;";
        logBtn.setStyle(btnStyle);
        cancelBtn.setStyle("-fx-background-color: #8e1a1a; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 4; -fx-padding: 5 10 5 10; -fx-font-size: 11px;");
        retryBtn.setText("Повторить");
        closeErrorBtn.setText(t("close"));
        retryBtn.setStyle("-fx-background-color: #2a5f8d; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 4; -fx-padding: 5 10 5 10; -fx-font-size: 11px;");
        closeErrorBtn.setStyle("-fx-background-color: #8e1a1a; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 4; -fx-padding: 5 10 5 10; -fx-font-size: 11px;");
        retryBtn.setVisible(false);
        retryBtn.setManaged(false);
        closeErrorBtn.setVisible(false);
        closeErrorBtn.setManaged(false);
        retryBtn.setOnAction(e -> { if (retryAction != null) retryAction.run(); });
        closeErrorBtn.setOnAction(e -> { if (closeErrorAction != null) closeErrorAction.run(); });

        // Группировка текстовой информации
        VBox mainInfo = new VBox(2, titleLabel, stageLabel);
        mainInfo.setAlignment(Pos.CENTER_LEFT);

        VBox sideInfo = new VBox(2, speedLabel, filesLabel, etaLabel);
        sideInfo.setAlignment(Pos.CENTER_RIGHT);
        HBox.setHgrow(mainInfo, Priority.ALWAYS);

        this.getChildren().addAll(logBtn, mainInfo, sideInfo, progressBar, percentLabel, cancelBtn,
            retryBtn, closeErrorBtn);

        setupLogWindow();
    }

    private void setupLogWindow() {
        logArea.setEditable(false);
        logArea.setWrapText(true);
logArea.setStyle("-fx-control-inner-background: " + Themes.Colors.BG_SECONDARY + "; -fx-text-fill: " + Themes.Colors.TEXT_PRIMARY + "; -fx-font-family: 'Courier New'; -fx-font-size: 11px;");

        logBtn.setOnAction(e -> {
            if (logStage == null) {
                logStage = new Stage();
                md.dankert.dankertcraft.utils.UIHelper.setAppIcon(logStage);
                logStage.setTitle(t("window.download.logs"));
                logStage.setWidth(800);
                logStage.setHeight(500);
                
                VBox logLayout = new VBox(10);
                logLayout.setPadding(new Insets(10));
                // use primary background from main theme
                logLayout.setStyle("-fx-background-color: " + Themes.Colors.BG_PRIMARY + ";");
                
                Label titleLabel = new Label("📋 Логирование процесса установки");
                titleLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: " + Themes.Colors.TEXT_PRIMARY + ";");
                
                HBox buttonBox = new HBox(10);
                buttonBox.setAlignment(Pos.CENTER_RIGHT);
                
                Button clearBtn = new Button("Очистить");
                clearBtn.setStyle("-fx-background-color: #2a2a2a; -fx-text-fill: white; -fx-cursor: hand; -fx-padding: 5 15 5 15;");
                clearBtn.setOnAction(ae -> logArea.clear());
                
                Button copyBtn = new Button("Копировать");
                copyBtn.setStyle("-fx-background-color: #2a2a2a; -fx-text-fill: white; -fx-cursor: hand; -fx-padding: 5 15 5 15;");
                copyBtn.setOnAction(ae -> {
                    String text = logArea.getSelectedText();
                    if (text == null || text.isEmpty()) {
                        text = logArea.getText();
                    }
                    Clipboard clipboard = Clipboard.getSystemClipboard();
                    ClipboardContent content = new ClipboardContent();
                    content.putString(text);
                    clipboard.setContent(content);
                });
                
                buttonBox.getChildren().addAll(clearBtn, copyBtn);
                
                VBox.setVgrow(logArea, Priority.ALWAYS);
                logLayout.getChildren().addAll(titleLabel, logArea, buttonBox);
                
                logStage.setScene(new Scene(logLayout));
                logStage.setOnCloseRequest(w -> {
                    // Ничего не делаем, окно просто закрывается
                });
            }
            logStage.show();
            logStage.toFront();
        });
    }

    public void start(String title, DownloadTask task) {
        start(title, task, null, null);
    }

    public void start(String title, DownloadTask task, Runnable onRetry, Runnable onErrorClose) {
        retryAction = onRetry;
        closeErrorAction = onErrorClose;
        logArea.clear();
        progressBar.progressProperty().unbind();
        
        // КРИТИЧНО: Сбросили состояние перед отображением
        resetInternalState();

        Platform.runLater(() -> {
            // ИСПРАВЛЕНО: Вернулись на setVisible/setManaged (resetInternalState уже восстановил видимость детей)
            this.setVisible(true);
            this.setManaged(true);
            titleLabel.setText(title);
            stageLabel.setText(t("label.stage.initializing"));
            // Принудительно пересчитываем CSS и layout всех элементов
            this.applyCss();
            this.layout();
        });

        progressBar.progressProperty().bind(task.progressProperty());

        // Слушатель для парсинга сообщения: "Stage|Files|Speed"
        task.messageProperty().addListener((obs, old, val) -> {
            if (val == null) return;

            // Добавляем в лог
            Platform.runLater(() -> logArea.appendText(val.replace("|", " - ") + "\n"));

            String[] parts = val.split("\\|");
            Platform.runLater(() -> {
                if (parts.length >= 1) stageLabel.setText(parts[0]);
                if (parts.length >= 2) {
                    String raw = parts[1].trim();
                    filesLabel.setText(formatFilesLabel(raw, task));
                }
                if (parts.length >= 3) speedLabel.setText(parts[2]);
            });
        });

        // Проценты
        task.progressProperty().addListener((obs, old, val) -> {
            if (val != null) {
                double p = val.doubleValue();
                Platform.runLater(() -> percentLabel.setText(p < 0 ? "..." : (int)(p * 100) + "%"));
            }
        });

        cancelBtn.setOnAction(e -> {
            if (task instanceof DownloadTask) {
                DownloadTask downloadTask = (DownloadTask) task;
                downloadTask.cancelDownload();
                downloadTask.cancel(true);
                deletePartialDownloads();
            } else {
                task.cancel();
            }
            hideBar();
        });
        task.setOnSucceeded(e -> {
            stageLabel.setText(t("label.stage.completed"));
            speedLabel.setText("0.00 MB/s");
            percentLabel.setText("100%");
            cancelBtn.setDisable(true);
            logBtn.setDisable(true);
            // Исчезаем через 2 секунды с анимацией
            new Thread(() -> {
                try {
                    Thread.sleep(2000);
                    hideBarWithAnimation();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }).start();
        });

        task.setOnFailed(e -> {
            progressBar.progressProperty().unbind();
            double progress = task.getProgress();
            progressBar.setProgress(progress >= 0 && progress <= 1 ? progress : 0);
            stageLabel.setText(t("label.stage.error"));
            stageLabel.setStyle("-fx-text-fill: #e74c3c;");
            String error = task.getException() == null ? t("label.stage.error") : task.getException().getMessage();
            if (error == null || error.trim().isEmpty()) error = t("label.stage.error");
            titleLabel.setText(error);
            cancelBtn.setVisible(false);
            cancelBtn.setManaged(false);
            retryBtn.setVisible(retryAction != null);
            retryBtn.setManaged(retryAction != null);
            closeErrorBtn.setVisible(true);
            closeErrorBtn.setManaged(true);
            this.setStyle("-fx-background-color: #250d0d; -fx-border-color: #8e1a1a; -fx-border-width: 1 0 0 0;");
            logArea.appendText(t("label.critical.error") + " " + error + "\n");
        });
    }

    public void hideBar() {
        Platform.runLater(() -> {
            // Полностью скрываем панель и удаляем из layout
            this.setVisible(false);
            this.setManaged(false);
            if (logStage != null) logStage.close();
        });
    }

    public void hideBarWithAnimation() {
        Platform.runLater(() -> {
            // Простая анимация исчезновения
            javafx.animation.FadeTransition fade = new javafx.animation.FadeTransition(Duration.millis(500), this);
            fade.setToValue(0.0);
            fade.setOnFinished(e -> hideBar());
            fade.play();
        });
    }

    /**
     * ✅ ПОЛНЫЙ ФИХ: Сбрасывает все внутренние состояния элементов UI перед переиспользованием.
     * Решает проблему когда бар появляется, но его содержимое невидимо при повторном запуске.
     */
    private void resetInternalState() {
        // Вос восстанавливаем видимость ВСЕХ дочерних элементов (критично после hideBar())
        for (javafx.scene.Node child : this.getChildren()) {
            child.setVisible(true);
            child.setManaged(true);
        }
        
        // Сбросить значения и стили всех элементов
        percentLabel.setText("0%");
        stageLabel.setStyle("-fx-text-fill: #aaa; -fx-font-size: 11px;");
        speedLabel.setText("0.00 MB/s");
        filesLabel.setText("0 / 0");
        etaLabel.setText("");
        etaLabel.setVisible(false);
        etaLabel.setManaged(false);
        progressBar.setProgress(0);
        cancelBtn.setDisable(false);
        logBtn.setDisable(false);
        cancelBtn.setVisible(true);
        cancelBtn.setManaged(true);
        retryBtn.setVisible(false);
        retryBtn.setManaged(false);
        closeErrorBtn.setVisible(false);
        closeErrorBtn.setManaged(false);
        this.setStyle("-fx-background-color: #0d1117; -fx-border-color: #333; -fx-border-width: 1 0 0 0;");
        this.setOpacity(1.0);
    }

    private void deletePartialDownloads() {
        String workDir = SystemContext.getWorkingDirectory();
        new Thread(() -> {
            try {
                File tempDir = new File(workDir);
                File[] tempFiles = tempDir.listFiles((dir, name) -> name.startsWith("java_temp") && name.endsWith(".tar.gz"));
                if (tempFiles != null) {
                    for (File f : tempFiles) f.delete();
                }
                LogService.info("[StatusBar] Временные файлы Java удалены");
            } catch (Exception e) {
                LogService.error("[StatusBar] Ошибка при удалении временных файлов: " + e.getMessage());
            }
        }).start();
    }

    // Форматируем метку файлов/байт и ETA, если возможно
    private String formatFilesLabel(String raw, DownloadTask task) {
        try {
            // raw может быть либо "123 / 456" (файлы) либо "12345 / 67890" (байты)
            String[] parts = raw.split("/");
            if (parts.length >= 2) {
                String left = parts[0].replaceAll("[^0-9]", "").trim();
                String right = parts[1].replaceAll("[^0-9]", "").trim();
                if (!left.isEmpty() && !right.isEmpty()) {
                    long a = Long.parseLong(left);
                    long b = Long.parseLong(right);
                    // Если числа большие (>1000) трактуем как байты
                    if (b > 1000) {
                        String humanLeft = humanReadableBytes(a);
                        String humanRight = humanReadableBytes(b);
                        // Попробуем вычислить ETA по скорости из speedLabel (формат "X.XX MB/s")
                        double speed = parseSpeedMbPerSec(speedLabel.getText());
                        if (speed > 0 && a < b) {
                            double remainMb = (b - a) / (1024.0 * 1024.0);
                            long seconds = (long) Math.max(0, Math.round(remainMb / speed));
                            etaLabel.setText("ETA: " + formatSeconds(seconds));
                            etaLabel.setVisible(true);
                            etaLabel.setManaged(true);
                        } else {
                            etaLabel.setText("");
                            etaLabel.setVisible(false);
                            etaLabel.setManaged(false);
                        }
                        return humanLeft + " / " + humanRight;
                    } else {
                        // Файловый формат
                        etaLabel.setVisible(false);
                        etaLabel.setManaged(false);
                        return a + " / " + b;
                    }
                }
            }
        } catch (Exception e) {
            // ignore parsing errors
        }
        etaLabel.setVisible(false);
        etaLabel.setManaged(false);
        return raw;
    }

    private static String humanReadableBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        String pre = "KMGTPE".charAt(exp-1) + "i";
        double val = bytes / Math.pow(1024, exp);
        return String.format("%.2f %sB", val, pre);
    }

    private static double parseSpeedMbPerSec(String text) {
        try {
            if (text == null) return 0;
            text = text.trim();
            if (text.endsWith("MB/s")) {
                return Double.parseDouble(text.replace("MB/s", "").trim());
            }
        } catch (Exception ignored) {}
        return 0;
    }

    private static String formatSeconds(long s) {
        long hours = s / 3600;
        long minutes = (s % 3600) / 60;
        long seconds = s % 60;
        if (hours > 0) return String.format("%02d:%02d:%02d", hours, minutes, seconds);
        return String.format("%02d:%02d", minutes, seconds);
    }
}