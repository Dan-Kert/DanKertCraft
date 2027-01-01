package md.dankert.dankertcraft.ui;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.util.Duration;
import javafx.beans.value.ChangeListener;
import md.dankert.dankertcraft.core.ProgressInfo;
import md.dankert.dankertcraft.utils.LanguageStrings;
import md.dankert.dankertcraft.utils.IconProvider;
import java.text.NumberFormat;
import java.util.Locale;

public class DownloadStatusBar extends VBox {
    private final ProgressBar progressBar = new ProgressBar();
    private final Label titleLabel = new Label();
    
    private String t(String key) {
        return LanguageStrings.get(key);
    }
    private final Label stageLabel = new Label();      // "Загрузка библиотек"
    private final Label filesLabel = new Label();      // "150 / 450"
    private final Label speedLabel = new Label();      // "12.4 MB/s"
    private final Label etaLabel = new Label();        // "ETA: 00:01"
    private final Label detailsLabel = new Label("—");
    private final Label percentLabel = new Label("0%");

    private final Button cancelBtn = new Button("Отмена");
    private final Button logBtn = new Button("Лог");
    private final Button retryBtn = new Button();
    private final Button closeErrorBtn = new Button();
    private Runnable retryAction;
    private Runnable closeErrorAction;
    private DownloadTask activeTask;
    private ChangeListener<ProgressInfo> progressListener;
    private ChangeListener<String> taskTitleListener;

    private final TextArea logArea = new TextArea(); // Для терминала
    private Stage logStage;

    public DownloadStatusBar() {
        this.setAlignment(Pos.CENTER_LEFT);
        this.setSpacing(4);
        this.setPadding(new Insets(6, 14, 6, 14));
        this.setMinHeight(68);
        this.setPrefHeight(68);
        this.setMaxHeight(68);
        // Используем цвет из главного меню для консистентности
        this.setStyle("-fx-background-color: " + Themes.Colors.BG_PRIMARY + "; -fx-border-color: " + Themes.Colors.BORDER_COLOR + "; -fx-border-width: 1 0 0 0;");
        // КРИТИЧНО: Скрываем полностью при инициализации
        this.setVisible(false);
        this.setManaged(false);

        // Настройка элементов
        progressBar.setMaxWidth(Double.MAX_VALUE);
        progressBar.setPrefHeight(6);
        progressBar.setMinHeight(6);
        progressBar.setMaxHeight(6);

        titleLabel.setStyle("-fx-text-fill: " + Themes.Colors.TEXT_PRIMARY + "; -fx-font-weight: bold; -fx-font-size: 13px;");
        stageLabel.setStyle("-fx-text-fill: " + Themes.Colors.TEXT_SECONDARY + "; -fx-font-size: 11px;");
        stageLabel.setTextOverrun(OverrunStyle.ELLIPSIS);
        filesLabel.setStyle("-fx-text-fill: " + Themes.Colors.TEXT_SECONDARY + "; -fx-font-size: 10px; -fx-font-family: monospace; -fx-min-height: 14px; -fx-pref-height: 14px;");
        speedLabel.setStyle("-fx-text-fill: " + Themes.Colors.SUCCESS_COLOR + "; -fx-font-size: 11px; -fx-font-family: monospace;");
        percentLabel.setStyle("-fx-text-fill: " + Themes.Colors.TEXT_ON_DARK + "; -fx-font-weight: bold; -fx-min-width: 45px;");
        etaLabel.setStyle("-fx-text-fill: " + Themes.Colors.ETA_TEXT + "; -fx-font-size: 11px;");
        etaLabel.setVisible(false);
        etaLabel.setManaged(true);

        String btnStyle = "-fx-background-color: " + Themes.Colors.BUTTON_INFO + "; -fx-text-fill: " + Themes.Colors.TEXT_ON_DARK + "; -fx-cursor: hand; -fx-background-radius: 4; -fx-padding: 5 10 5 10; -fx-font-size: 11px;";
        logBtn.setStyle(btnStyle);
        cancelBtn.setStyle("-fx-background-color: " + Themes.Colors.BUTTON_DANGER + "; -fx-text-fill: " + Themes.Colors.TEXT_ON_DARK + "; -fx-cursor: hand; -fx-background-radius: 4; -fx-padding: 5 10 5 10; -fx-font-size: 11px;");
        retryBtn.setText("Повторить");
        closeErrorBtn.setText(t("close"));
        retryBtn.setStyle(btnStyle);
        closeErrorBtn.setStyle("-fx-background-color: " + Themes.Colors.BUTTON_DANGER + "; -fx-text-fill: " + Themes.Colors.TEXT_ON_DARK + "; -fx-cursor: hand; -fx-background-radius: 4; -fx-padding: 5 10 5 10; -fx-font-size: 11px;");
        retryBtn.setMinWidth(Region.USE_PREF_SIZE);
        closeErrorBtn.setMinWidth(Region.USE_PREF_SIZE);
        retryBtn.setVisible(false);
        retryBtn.setManaged(false);
        closeErrorBtn.setVisible(false);
        closeErrorBtn.setManaged(false);
        retryBtn.setOnAction(e -> { if (retryAction != null) retryAction.run(); });
        closeErrorBtn.setOnAction(e -> { if (closeErrorAction != null) closeErrorAction.run(); });

        VBox mainInfo = new VBox(1, titleLabel, stageLabel);
        mainInfo.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(mainInfo, Priority.ALWAYS);
        HBox topRow = new HBox(10, logBtn, mainInfo, percentLabel, cancelBtn, retryBtn, closeErrorBtn);
        topRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(progressBar, Priority.ALWAYS);
        detailsLabel.setStyle("-fx-text-fill: " + Themes.Colors.TEXT_SECONDARY + "; -fx-font-size: 10px; -fx-font-family: monospace; -fx-min-height: 14px; -fx-pref-height: 14px;");
        detailsLabel.setMinHeight(14);
        detailsLabel.setPrefHeight(14);
        detailsLabel.setMaxHeight(14);
        this.getChildren().addAll(topRow, progressBar, detailsLabel);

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
                
                Label titleLabel = new Label("Логирование процесса установки");
                titleLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: " + Themes.Colors.TEXT_PRIMARY + ";");
                titleLabel.setGraphic(IconProvider.getIcon(IconProvider.CLIPBOARD, 18));
                titleLabel.setGraphicTextGap(8);
                
                HBox buttonBox = new HBox(10);
                buttonBox.setAlignment(Pos.CENTER_RIGHT);
                
                Button clearBtn = new Button("Очистить");
                    clearBtn.setStyle("-fx-background-color: " + Themes.Colors.BUTTON_SECONDARY + "; -fx-text-fill: " + Themes.Colors.TEXT_ON_DARK + "; -fx-cursor: hand; -fx-padding: 5 15 5 15;");
                clearBtn.setOnAction(ae -> logArea.clear());
                
                Button copyBtn = new Button("Копировать");
                copyBtn.setStyle("-fx-background-color: " + Themes.Colors.BUTTON_SECONDARY + "; -fx-text-fill: " + Themes.Colors.TEXT_ON_DARK + "; -fx-cursor: hand; -fx-padding: 5 15 5 15;");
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
                md.dankert.dankertcraft.utils.UIHelper.configureStage(logStage);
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
        if (activeTask != null && progressListener != null) {
            activeTask.progressInfoProperty().removeListener(progressListener);
        }
        if (activeTask != null && taskTitleListener != null) activeTask.titleProperty().removeListener(taskTitleListener);
        activeTask = task;
        logArea.clear();
        progressBar.progressProperty().unbind();
        
        // КРИТИЧНО: Сбросили состояние перед отображением
        resetInternalState();

        Platform.runLater(() -> {
            // ИСПРАВЛЕНО: Вернулись на setVisible/setManaged (resetInternalState уже восстановил видимость детей)
            this.setVisible(true);
            this.setManaged(true);
            titleLabel.setText(String.format(t("install.progress.title"), title));
            stageLabel.setText(t("label.stage.initializing"));
            // Принудительно пересчитываем CSS и layout всех элементов
            this.applyCss();
            this.layout();
        });

        progressBar.progressProperty().bind(task.progressProperty());

        progressListener = (obs, oldInfo, info) -> updateProgressDisplay(info);
        task.progressInfoProperty().addListener(progressListener);
        updateProgressDisplay(task.progressInfoProperty().get());
        taskTitleListener = (obs, oldTitle, newTitle) -> {
            if (newTitle != null && !newTitle.isBlank()) titleLabel.setText(newTitle);
        };
        task.titleProperty().addListener(taskTitleListener);

        // Текстовые сообщения идут в журнал отдельно и не используются для вычислений.
        task.messageProperty().addListener((obs, old, val) -> {
            if (val == null) return;
            Platform.runLater(() -> logArea.appendText(val + "\n"));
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
            } else {
                task.cancel();
            }
            hideBar();
        });
        task.setOnSucceeded(e -> {
            stageLabel.setText(t("label.stage.completed"));
            detailsLabel.setText("—");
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
            stageLabel.setStyle("-fx-text-fill: " + Themes.Colors.ERROR_COLOR + "; -fx-font-size: 11px;");
            String error = task.getException() == null ? t("label.stage.error") : task.getException().getMessage();
            if (error == null || error.trim().isEmpty()) error = t("label.stage.error");
            titleLabel.setText(error);
            cancelBtn.setVisible(false);
            cancelBtn.setManaged(false);
            retryBtn.setVisible(retryAction != null);
            retryBtn.setManaged(retryAction != null);
            closeErrorBtn.setVisible(true);
            closeErrorBtn.setManaged(true);
            this.setStyle("-fx-background-color: derive(" + Themes.Colors.BG_PRIMARY + ", -15%); -fx-border-color: " + Themes.Colors.ERROR_COLOR + "; -fx-border-width: 1 0 0 0;");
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
     * ПОЛНЫЙ ФИКС: Сбрасывает все внутренние состояния элементов UI перед переиспользованием.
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
        stageLabel.setStyle("-fx-text-fill: " + Themes.Colors.STAGE_TEXT + "; -fx-font-size: 11px;");
        detailsLabel.setText("—");
        etaLabel.setText("");
        etaLabel.setVisible(false);
        progressBar.setProgress(0);
        cancelBtn.setDisable(false);
        logBtn.setDisable(false);
        cancelBtn.setVisible(true);
        cancelBtn.setManaged(true);
        retryBtn.setVisible(false);
        retryBtn.setManaged(false);
        closeErrorBtn.setVisible(false);
        closeErrorBtn.setManaged(false);
        this.setStyle("-fx-background-color: " + Themes.Colors.BG_PRIMARY + "; -fx-border-color: " + Themes.Colors.BORDER_COLOR + "; -fx-border-width: 1 0 0 0;");
        this.setOpacity(1.0);
    }

    private void updateProgressDisplay(ProgressInfo info) {
        if (info == null) return;
        stageLabel.setText(info.stage());
        StringBuilder details = new StringBuilder();
        if (info.speedBytesPerSec() > 0) details.append(formatSpeed(info.speedBytesPerSec()));
        if (info.bytesTotal() > 0) appendDetail(details, humanReadableBytes(info.bytesDone()) + " / " + humanReadableBytes(info.bytesTotal()));
        if (info.etaSeconds() >= 0) appendDetail(details, String.format(t("install.progress.eta"), formatSeconds(info.etaSeconds())));
        if (info.filesTotal() > 0) appendDetail(details, String.format(t("install.progress.files"), info.filesDone(), info.filesTotal()));
        detailsLabel.setText(details.length() == 0 ? "—" : details.toString());
    }

    private static void appendDetail(StringBuilder builder, String value) {
        if (builder.length() > 0) builder.append(" · ");
        builder.append(value);
    }

    private static String humanReadableBytes(long bytes) {
        if (bytes < 1000) return String.format("%d %s", bytes, LanguageStrings.get("install.progress.unit.b"));
        int exp = Math.min(4, (int) (Math.log(bytes) / Math.log(1000)));
        String[] units = {"", LanguageStrings.get("install.progress.unit.kb"),
                LanguageStrings.get("install.progress.unit.mb"), LanguageStrings.get("install.progress.unit.gb"), "ТБ"};
        return number(bytes / Math.pow(1000, exp)) + " " + units[exp];
    }

    private static String formatSpeed(double bytesPerSecond) {
        String unit = LanguageStrings.get("install.progress.unit.bps");
        double value = bytesPerSecond;
        if (value >= 1_000_000) {
            value /= 1_000_000;
            unit = LanguageStrings.get("install.progress.unit.mbps");
        } else if (value >= 1_000) {
            value /= 1_000;
            unit = LanguageStrings.get("install.progress.unit.kbps");
        }
        return number(value) + " " + unit;
    }

    private static String number(double value) {
        NumberFormat format = NumberFormat.getNumberInstance(Locale.forLanguageTag(LanguageStrings.getCurrentLanguage()));
        format.setMinimumFractionDigits(1);
        format.setMaximumFractionDigits(1);
        return format.format(value);
    }

    private static String formatSeconds(long s) {
        long hours = s / 3600;
        long minutes = (s % 3600) / 60;
        long seconds = s % 60;
        if (hours > 0) return String.format("%02d:%02d:%02d", hours, minutes, seconds);
        return String.format("%02d:%02d", minutes, seconds);
    }
}