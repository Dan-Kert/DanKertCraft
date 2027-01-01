package md.dankert.dankertcraft.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.*;
import md.dankert.dankertcraft.utils.LanguageStrings;
import md.dankert.dankertcraft.utils.IconProvider;

public class NewsPanel extends StackPane {

    private String t(String key) {
        return LanguageStrings.get(key);
    }

    public NewsPanel() {
        this.setPadding(new Insets(25));
        this.setPrefHeight(180);
        this.setMaxWidth(Double.MAX_VALUE);

        // Основной контейнер с градиентом
        VBox content = new VBox(10);
        content.setAlignment(Pos.CENTER_LEFT);
        content.setPadding(new Insets(20));

        // Стильный глубокий градиент с бордером
        content.setStyle(
                "-fx-background-color: linear-gradient(to bottom right, " + Themes.Colors.NEWS_GRADIENT_START + ", " + Themes.Colors.NEWS_GRADIENT_MIDDLE + ", " + Themes.Colors.NEWS_GRADIENT_END + "); " +
                        "-fx-background-radius: 15; " +
                        "-fx-border-color: " + Themes.Colors.NEWS_BORDER + "; " +
                        "-fx-border-width: 1; " +
                        "-fx-border-radius: 15;"
        );

        // 1. Верхняя строка: Приветствие + Статус
        HBox topRow = new HBox(10);
        topRow.setAlignment(Pos.CENTER_LEFT);

        Label welcome = new Label("YJDJDJDJDJD");
        welcome.setStyle("-fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: " + Themes.Colors.ACCENT_COLOR + "; -fx-letter-spacing: 1.5px;");

        // 2. Заголовок
        Label newsTitle = new Label("DanKertCraft Beta TEST");
        newsTitle.setStyle("-fx-font-size: 26px; -fx-font-weight: 900; -fx-text-fill: " + Themes.Colors.TEXT_ON_DARK + "; -fx-effect: dropshadow(three-pass-box, " + Themes.Colors.NEWS_TITLE_SHADOW + ", 10, 0, 0, 0);");

        // 3. Текст описания
        Label newsText = new Label(IconProvider.extractText(t("news.test")));
        newsText.setWrapText(true);
        newsText.setStyle("-fx-font-size: 13px; -fx-text-fill: " + Themes.Colors.TEXT_PRIMARY + "; -fx-line-spacing: 5;");

        content.getChildren().addAll(topRow, newsTitle, newsText);
        this.getChildren().add(content);

        // Эффект при наведении
        this.setOnMouseEntered(e -> content.setStyle(
                "-fx-background-color: linear-gradient(to bottom right, " + Themes.Colors.NEWS_HOVER_GRADIENT_START + ", " + Themes.Colors.NEWS_HOVER_GRADIENT_MIDDLE + ", " + Themes.Colors.NEWS_HOVER_GRADIENT_END + "); " +
                    "-fx-background-radius: 15; -fx-border-color: " + Themes.Colors.NEWS_BORDER_HOVER + "; -fx-border-width: 1; -fx-border-radius: 15;"
        ));
        this.setOnMouseExited(e -> content.setStyle(
                "-fx-background-color: linear-gradient(to bottom right, " + Themes.Colors.NEWS_GRADIENT_START + ", " + Themes.Colors.NEWS_GRADIENT_MIDDLE + ", " + Themes.Colors.NEWS_GRADIENT_END + "); " +
                    "-fx-background-radius: 15; -fx-border-color: " + Themes.Colors.NEWS_BORDER + "; -fx-border-width: 1; -fx-border-radius: 15;"
        ));
    }
}