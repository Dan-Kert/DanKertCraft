package md.dankert.dankertcraft.ui;

import javafx.scene.Scene;
import md.dankert.dankertcraft.utils.LogService;

/**
 * ЕДИНСТВЕННЫЙ файл со ВСЕМИ стилями приложения DanKertCraft Launcher.
 * Используется современная темная цветовая схема (GitHub Dark Mode).
 */
public class Themes {

    // ==========================================
    // ЦВЕТОВАЯ СХЕМА
    // ==========================================
    public static class Colors {
        public static final String BG_PRIMARY = "#0d1117";        // Основной фон
        public static final String BG_SECONDARY = "#161b22";      // Вторичный фон (панели)
        public static final String BG_TERTIARY = "#21262d";       // Третичный фон (ховер)

        public static final String TEXT_PRIMARY = "#e6edf3";      // Основной текст
        public static final String TEXT_SECONDARY = "#8b949e";    // Вторичный текст
        public static final String TEXT_ON_DARK = "#ffffff";

        public static final String BORDER_COLOR = "#30363d";      // Границы
        public static final String BUTTON_PRIMARY = "#238636";    // Основная кнопка (зеленая)
        public static final String BUTTON_HOVER = "#2ea043";      // Ховер кнопки
        public static final String BUTTON_SECONDARY = "#30363d";
        public static final String BUTTON_DANGER = "#8e1a1a";
        public static final String BUTTON_INFO = "#2a5f8d";
        public static final String ACCENT_COLOR = "#58a6ff";      // Синий акцент
        public static final String ACCENT_SOFT = "rgba(88,166,255,0.15)";
        public static final String OVERLAY = "rgba(0,0,0,0.64)";

        public static final String ERROR_COLOR = "#f85149";       // Ошибка
        public static final String WARNING_COLOR = "#d29922";     // Предупреждение
        public static final String SUCCESS_COLOR = "#238636";     // Успех (зеленый, идентичен BUTTON_PRIMARY)

        public static final String INSTANCE_INFO_BORDER = "#252525";
        public static final String SAVE_BUTTON_GREEN = "#27ae60";
        public static final String LOG_DESCRIPTION = "#95a5a6";
        public static final String CRASH_BACKGROUND = "#0f0f0f";
        public static final String LEGACY_ERROR = "#e74c3c";
        public static final String ETA_TEXT = "#999";
        public static final String STAGE_TEXT = "#aaa";
        public static final String ICON_SELECTOR_BORDER = "#333";

        public static final String NEWS_GRADIENT_START = "#1e3c72";
        public static final String NEWS_GRADIENT_MIDDLE = "#2a5298";
        public static final String NEWS_GRADIENT_END = "#0f2027";
        public static final String NEWS_HOVER_GRADIENT_START = "#244a8d";
        public static final String NEWS_HOVER_GRADIENT_MIDDLE = "#3462b4";
        public static final String NEWS_HOVER_GRADIENT_END = "#162d36";
        public static final String NEWS_BORDER = "rgba(255,255,255,0.1)";
        public static final String NEWS_BORDER_HOVER = "rgba(255,255,255,0.3)";
        public static final String NEWS_TITLE_SHADOW = "rgba(0,0,0,0.3)";
    }

    // ==========================================
    // РАЗМЕРЫ
    // ==========================================
    public static class Sizes {
        public static final int BORDER_RADIUS = 8;
        public static final int PADDING_MEDIUM = 10;

        public static final int FONT_MEDIUM = 12;
        public static final int FONT_TITLE = 18;
        public static final int FONT_HEADER = 20;
    }

    // ==========================================
    // МЕТОДЫ ДЛЯ ИНЛАЙН СТИЛЕЙ (Если нужны в коде)
    // ==========================================
    public static String getButtonStyle() {
        return "-fx-background-color: " + Colors.BUTTON_PRIMARY + "; -fx-text-fill: white; " +
                "-fx-font-weight: bold; -fx-background-radius: 8; -fx-cursor: hand;";
    }

    public static String getTitleStyle() {
        return "-fx-font-size: " + Sizes.FONT_TITLE + "px; -fx-font-weight: bold; -fx-text-fill: " + Colors.TEXT_PRIMARY + ";";
    }

    // ==========================================
    // ГЕНЕРАЦИЯ ПОЛНОГО CSS
    // ==========================================
    private static String buildThemeCSS() {
        return ".root { " +
                "-fx-base: " + Colors.BG_PRIMARY + "; " +
                "-fx-background: " + Colors.BG_PRIMARY + "; " +
                "-fx-control-inner-background: " + Colors.BG_PRIMARY + "; " +
                "-fx-font-family: 'Segoe UI', Helvetica, Arial, sans-serif; " +
                "-fx-text-fill: " + Colors.TEXT_PRIMARY + "; " +
                // Исправляем синий фокус и цвет выделения в ComboBox глобально
                "-fx-selection-bar: " + Colors.BG_TERTIARY + "; " +
                "-fx-selection-bar-non-focused: " + Colors.BG_TERTIARY + "; " +
                "-fx-focus-color: transparent; " +
                "-fx-faint-focus-color: transparent; " +
                "} " +

                ".label { -fx-text-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".text-field, .text-area, .combo-box { -fx-text-fill: " + Colors.TEXT_PRIMARY + "; -fx-prompt-text-fill: " + Colors.TEXT_SECONDARY + "; } " +
                ".text-field:disabled, .text-area:disabled, .combo-box:disabled, .button:disabled, .check-box:disabled, .radio-button:disabled { -fx-opacity: 0.72; -fx-text-fill: " + Colors.TEXT_SECONDARY + "; } " +
                ".check-box .text, .radio-button .text { -fx-fill: " + Colors.TEXT_PRIMARY + "; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".combo-box .list-cell, .combo-box-popup .list-view, .combo-box-popup .list-cell, .tooltip, .context-menu { -fx-text-fill: " + Colors.TEXT_PRIMARY + "; -fx-background-color: " + Colors.BG_SECONDARY + "; } " +
                ".context-menu { -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-padding: 0; } " +
                ".menu-item { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-padding: 8 12; } " +
                ".menu-item .label { -fx-background-color: transparent; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".menu-item:focused, .menu-item:hover { -fx-background-color: " + Colors.BG_TERTIARY + "; } " +
                ".menu-item:focused .label, .menu-item:hover .label { -fx-background-color: transparent; } " +
                ".instance-settings-menu { -fx-background-color: " + Colors.BG_PRIMARY + "; -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-border-radius: 5; -fx-background-radius: 5; -fx-padding: 0; } " +
                ".instance-settings-menu .menu-item { -fx-padding: 10 20; } " +
                ".instance-settings-menu .menu-item .label { -fx-font-size: 13px; } " +
                ".instance-settings-menu .menu-item .graphic-container, .instance-settings-menu .menu-item .left-container { -fx-background-color: transparent; } " +
                ".instance-settings-menu .danger-menu-item .label { -fx-text-fill: " + Colors.ERROR_COLOR + "; } " +
                ".instance-settings-menu .separator .line { -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-border-width: 1 0 0 0; } " +
                ".hyperlink { -fx-text-fill: " + Colors.ACCENT_COLOR + "; } " +

                ".button { " +
                "-fx-background-color: " + Colors.BUTTON_PRIMARY + "; " +
                "-fx-text-fill: #ffffff; " +
                "-fx-background-radius: 8; " +
                "-fx-font-weight: bold; " +
                "-fx-cursor: hand; " +
                "-fx-padding: 8 15; " +
                "} " +
                ".button:hover { -fx-background-color: " + Colors.BUTTON_HOVER + "; } " +
                ".button:pressed { -fx-background-color: #1f6934; } " +

                ".text-field, .text-area { " +
                "-fx-background-color: " + Colors.BG_SECONDARY + "; " +
                "-fx-text-fill: " + Colors.TEXT_PRIMARY + "; " +
                "-fx-border-color: " + Colors.BORDER_COLOR + "; " +
                "-fx-border-radius: 5; " +
                "-fx-background-radius: 5; " +
                "} " +
                ".text-field:focused { -fx-border-color: " + Colors.ACCENT_COLOR + "; } " +

                ".combo-box { " +
                "-fx-background-color: " + Colors.BG_SECONDARY + "; " +
                "-fx-text-fill: " + Colors.TEXT_PRIMARY + "; " +
                "-fx-border-color: " + Colors.BORDER_COLOR + "; " +
                "-fx-border-radius: 5; " +
                "} " +
                ".combo-box:hover, .combo-box:focused, .combo-box:showing { " +
                "-fx-background-color: " + Colors.BG_TERTIARY + "; " +
                "-fx-border-color: " + Colors.BORDER_COLOR + "; " +
                "-fx-effect: none; " +
                "} " +
                ".combo-box .list-cell { -fx-background-color: transparent; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".combo-box-popup .list-view { " +
                "-fx-background-color: " + Colors.BG_SECONDARY + "; " +
                "-fx-border-color: " + Colors.BORDER_COLOR + "; " +
                "} " +
                ".combo-box-popup .list-cell:hover, .combo-box-popup .list-cell:selected { " +
                "-fx-background-color: " + Colors.BG_TERTIARY + "; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".combo-box-popup .list-cell { -fx-padding: 10; } " +

                ".list-view { " +
                "-fx-background-color: " + Colors.BG_PRIMARY + "; " +
                "-fx-control-inner-background: " + Colors.BG_PRIMARY + "; " +
                "-fx-border-color: " + Colors.BORDER_COLOR + "; " +
                "-fx-border-radius: 6; -fx-background-radius: 6; " +
                "} " +

                ".list-cell { " +
                "-fx-background-color: transparent; " +
                "-fx-text-fill: " + Colors.TEXT_PRIMARY + "; " +
                "} " +
                ".list-cell:filled:hover { -fx-background-color: " + Colors.BG_TERTIARY + "; } " +
                ".list-cell:filled:selected, .list-cell:filled:selected:hover { " +
                "-fx-background-color: " + Colors.BG_TERTIARY + "; " +
                "-fx-text-fill: " + Colors.TEXT_PRIMARY + "; " +
                "} " +

                ".scroll-pane { -fx-background-color: transparent; -fx-background: transparent; } " +
                ".scroll-pane .viewport { -fx-background-color: transparent; } " +

                ".scroll-bar { -fx-background-color: " + Colors.BG_PRIMARY + "; -fx-background: " + Colors.BG_PRIMARY + "; } " +
                ".scroll-bar .track { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-background-radius: 5; } " +
                ".scroll-bar .thumb { " +
                "-fx-background-color: #3a424c; " +
                "-fx-background-radius: 5; " +
                "} " +
                ".scroll-bar .thumb:hover { -fx-background-color: #56616d; } " +
                ".scroll-bar .increment-button, .scroll-bar .decrement-button { -fx-background-color: " + Colors.BG_PRIMARY + "; -fx-padding: 3; } " +
                ".scroll-bar .increment-arrow, .scroll-bar .decrement-arrow { -fx-background-color: " + Colors.TEXT_SECONDARY + "; } " +
                ".text-area .content { -fx-background-color: " + Colors.BG_SECONDARY + "; } " +
                ".list-view .virtual-flow, .table-view .virtual-flow { -fx-background-color: " + Colors.BG_PRIMARY + "; } " +

                ".progress-bar { -fx-accent: " + Colors.BUTTON_PRIMARY + "; } " +
                ".progress-bar .track { -fx-background-color: " + Colors.BG_SECONDARY + "; } " +

                ".game-card { " +
                "-fx-background-color: rgba(255,255,255,0.03); " +
                "-fx-border-color: rgba(255,255,255,0.08); " +
                "-fx-border-radius: 16; " +
                "-fx-background-radius: 16; -fx-border-width: 1; " +
                "} " +
                ".game-card:hover { " +
                "-fx-background-color: rgba(255,255,255,0.08); " +
                "-fx-border-color: rgba(255,255,255,0.2); " +
                "-fx-scale-x: 1.05; -fx-scale-y: 1.05; -fx-cursor: hand; " +
                "} " +

                ".recent-card { -fx-background-color: #1e1e1e; -fx-background-radius: 8; } " +
                ".recent-card:hover { -fx-background-color: #252525; -fx-cursor: hand; } " +

                ".hyperlink { -fx-text-fill: " + Colors.ACCENT_COLOR + "; } " +

                ".category-tab { " +
                "-fx-background-color: " + Colors.BG_SECONDARY + "; " +
                "-fx-text-fill: " + Colors.TEXT_SECONDARY + "; " +
                "-fx-cursor: hand; -fx-padding: 8 15; -fx-font-weight: bold; " +
                "-fx-background-radius: 6; -fx-border-radius: 6; " +
                "} " +
                ".category-tab:selected { " +
                "-fx-background-color: " + Colors.BG_TERTIARY + "; " +
                "-fx-text-fill: " + Colors.TEXT_PRIMARY + "; " +
                "-fx-border-color: " + Colors.ACCENT_COLOR + "; " +
                "-fx-border-width: 0 0 2 0; " +
                "} " +

                ".button-secondary { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-border-radius: 8; -fx-background-radius: 8; } " +
                ".button-secondary:hover { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-border-color: " + Colors.ACCENT_COLOR + "; } " +
                ".button-primary { -fx-background-color: " + Colors.BUTTON_PRIMARY + "; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".mods-page { -fx-background-color: " + Colors.BG_PRIMARY + "; } " +
                ".mods-page .button { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-border-radius: 8; -fx-background-radius: 8; } " +
                ".mods-page .button:hover { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-border-color: " + Colors.ACCENT_COLOR + "; } " +
                ".mods-page .button-primary { -fx-background-color: " + Colors.BUTTON_PRIMARY + "; -fx-border-color: " + Colors.BUTTON_PRIMARY + "; } " +
                ".mods-page .button-primary:hover { -fx-background-color: " + Colors.BUTTON_HOVER + "; } " +
                ".mods-page-title { -fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".mods-subtitle, .mods-muted { -fx-text-fill: " + Colors.TEXT_SECONDARY + "; -fx-font-size: 11px; } " +
                ".mods-empty-message { -fx-font-size: 16px; -fx-text-fill: " + Colors.TEXT_SECONDARY + "; } " +
                ".mods-error { -fx-text-fill: " + Colors.ERROR_COLOR + "; } " +
                ".mods-segmented-tabs { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-background-radius: 10; -fx-padding: 3; -fx-spacing: 2; } " +
                ".mods-segmented-tabs .toggle-button { -fx-background-color: transparent; -fx-text-fill: " + Colors.TEXT_SECONDARY + "; -fx-background-radius: 8; -fx-border-color: transparent; -fx-padding: 8 16; } " +
                ".mods-segmented-tabs .toggle-button:selected { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; -fx-border-color: " + Colors.ACCENT_COLOR + "; -fx-border-width: 0 0 2 0; } " +
                ".mods-search-field { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-border-radius: 8; -fx-background-radius: 8; } " +
                ".mods-sort-box { -fx-pref-width: 150; } " +
                ".mods-filter-button { -fx-pref-height: 34; -fx-min-height: 34; -fx-max-height: 34; -fx-min-width: 0; -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 0 10; -fx-font-size: 12px; -fx-font-weight: normal; } " +
                ".mods-filter-button:hover, .mods-filter-button:showing { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-border-color: " + Colors.ACCENT_COLOR + "; } " +
                ".mods-filter-button:selected { -fx-background-color: " + Colors.ACCENT_SOFT + "; -fx-border-color: " + Colors.ACCENT_COLOR + "; -fx-text-fill: " + Colors.ACCENT_COLOR + "; } " +
                ".mods-filter-button .arrow-button { -fx-background-color: transparent; -fx-padding: 0 3 0 7; } " +
                ".mods-filter-button .arrow { -fx-background-color: " + Colors.TEXT_SECONDARY + "; } " +
                ".mods-filter-button .label { -fx-text-fill: " + Colors.TEXT_PRIMARY + "; -fx-padding: 0; } " +
                ".mods-category-chips { -fx-padding: 4 2; } " +
                ".mods-chip-scroll { -fx-background-color: transparent; -fx-background: transparent; -fx-padding: 0; } " +
                ".mods-category-chip { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-text-fill: " + Colors.TEXT_SECONDARY + "; -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-border-radius: 20; -fx-background-radius: 20; -fx-padding: 6 12; -fx-font-weight: normal; } " +
                ".mods-category-chip:selected, .mods-category-chip.selected { -fx-background-color: " + Colors.ACCENT_SOFT + "; -fx-border-color: " + Colors.ACCENT_COLOR + "; -fx-text-fill: " + Colors.ACCENT_COLOR + "; } " +
                ".mods-catalog-state { -fx-text-fill: " + Colors.TEXT_SECONDARY + "; -fx-padding: 4 0; } " +
                ".mods-results-scroll, .mods-details-scroll { -fx-background-color: transparent; -fx-background: transparent; } " +
                ".mods-results-scroll .viewport, .mods-details-scroll .viewport { -fx-background-color: transparent; } " +
                ".mods-project-card { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-background-radius: 10; -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-border-radius: 10; -fx-cursor: hand; } " +
                ".mods-project-card:hover, .mods-project-card.hovered { -fx-border-color: " + Colors.ACCENT_COLOR + "; -fx-background-color: " + Colors.BG_TERTIARY + "; } " +
                ".mods-card-title, .mods-detail-title { -fx-font-weight: bold; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".mods-detail-title { -fx-font-size: 18px; } " +
                ".mods-card-description { -fx-text-fill: " + Colors.TEXT_SECONDARY + "; -fx-font-size: 11px; } " +
                ".mods-tag-chip { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-text-fill: " + Colors.TEXT_SECONDARY + "; -fx-padding: 2 7; -fx-background-radius: 10; -fx-font-size: 10px; } " +
                ".mods-details-overlay { -fx-background-color: transparent; } " +
                ".mods-details-scrim { -fx-background-color: " + Colors.OVERLAY + "; } " +
                ".mods-details-drawer { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-border-width: 0 0 0 1; -fx-padding: 18; } " +
                ".mods-install-footer { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-border-color: " + Colors.BORDER_COLOR + " transparent transparent transparent; -fx-border-width: 1 0 0 0; -fx-padding: 12 14; } " +
                ".mods-details-scroll .scroll-bar:vertical .increment-button, .mods-details-scroll .scroll-bar:vertical .decrement-button { -fx-pref-height: 0; -fx-min-height: 0; -fx-max-height: 0; -fx-padding: 0; -fx-opacity: 0; } " +
                ".mods-details-scroll .scroll-bar:horizontal .increment-button, .mods-details-scroll .scroll-bar:horizontal .decrement-button { -fx-pref-width: 0; -fx-min-width: 0; -fx-max-width: 0; -fx-padding: 0; -fx-opacity: 0; } " +
                ".mods-details-scroll .scroll-bar:vertical { -fx-pref-width: 6; -fx-background-color: transparent; } .mods-details-scroll .scroll-bar:horizontal { -fx-pref-height: 6; -fx-background-color: transparent; } " +
                ".mods-details-scroll .scroll-bar .thumb { -fx-background-color: " + Colors.BORDER_COLOR + "; -fx-background-radius: 6; } .mods-details-scroll .scroll-bar .thumb:hover { -fx-background-color: " + Colors.TEXT_SECONDARY + "; } " +
                ".mods-details-content { -fx-padding: 4; } " +
                ".mods-detail-section { -fx-padding: 12 0 4 0; -fx-border-color: transparent transparent " + Colors.BORDER_COLOR + " transparent; -fx-border-width: 0 0 1 0; } " +
                ".mods-detail-section-title { -fx-font-size: 17px; -fx-font-weight: bold; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".mods-version-row { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-background-radius: 8; -fx-padding: 8; } " +
                ".mods-gallery-grid { -fx-padding: 2; } " +
                ".mods-gallery-tile { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-background-radius: 8; -fx-padding: 3; -fx-cursor: hand; } " +
                ".mods-gallery-tile:hover { -fx-border-color: " + Colors.ACCENT_COLOR + "; -fx-border-radius: 8; } " +
                ".mods-markdown-image { -fx-padding: 6 0; } " +
                ".mods-section-title { -fx-text-fill: " + Colors.TEXT_PRIMARY + "; -fx-font-weight: bold; } " +
                ".mods-gallery-frame { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-background-radius: 10; -fx-alignment: center; -fx-pref-height: 180; } " +
                ".mods-gallery-arrow, .mods-gallery-dot { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; -fx-padding: 5 9; } " +
                ".mods-gallery-dot.selected { -fx-text-fill: " + Colors.ACCENT_COLOR + "; } " +
                ".mods-gallery-fullscreen { -fx-background-color: " + Colors.BG_PRIMARY + "; -fx-padding: 24; } " +
                ".mods-external-link { -fx-text-fill: " + Colors.ACCENT_COLOR + "; -fx-padding: 0; } " +
                ".mods-markdown { -fx-padding: 4 0; } " +
                ".mods-markdown Text { -fx-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".mods-markdown-paragraph { -fx-line-spacing: 2; -fx-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".mods-markdown-heading { -fx-font-size: 17px; -fx-font-weight: bold; -fx-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".mods-markdown-h1 { -fx-font-size: 24px; } .mods-markdown-h2 { -fx-font-size: 21px; } .mods-markdown-h3 { -fx-font-size: 18px; } " +
                ".mods-markdown-list { -fx-fill: " + Colors.TEXT_PRIMARY + "; } .mods-markdown-list-marker { -fx-text-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".mods-markdown-code-block { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-background-radius: 8; -fx-padding: 12; -fx-font-family: monospace; -fx-text-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".mods-code { -fx-fill: " + Colors.ACCENT_COLOR + "; -fx-font-family: monospace; } " +
                ".mods-markdown-bold { -fx-font-weight: bold; -fx-fill: " + Colors.TEXT_PRIMARY + "; } .mods-markdown-italic { -fx-font-style: italic; } .mods-markdown-strike { -fx-strikethrough: true; } " +
                ".mods-markdown-quote { -fx-border-color: transparent transparent transparent " + Colors.ACCENT_COLOR + "; -fx-border-width: 0 0 0 3; -fx-padding: 4 0 4 12; } " +
                ".mods-markdown-link, .mods-markdown .hyperlink { -fx-text-fill: " + Colors.ACCENT_COLOR + "; -fx-underline: true; } .mods-markdown-link:hover, .mods-markdown .hyperlink:hover { -fx-text-fill: " + Colors.BUTTON_HOVER + "; } " +
                ".mods-markdown Text.mods-markdown-link-text { -fx-fill: " + Colors.ACCENT_COLOR + "; -fx-underline: true; } .mods-markdown Text.mods-markdown-link-text:hover { -fx-fill: " + Colors.BUTTON_HOVER + "; } " +
                ".mods-markdown-badge { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-background-radius: 5; -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-border-radius: 5; -fx-padding: 3 7; -fx-text-fill: " + Colors.ACCENT_COLOR + "; } " +
                ".mods-markdown-table { -fx-hgap: 0; -fx-vgap: 0; } .mods-markdown-table-cell { -fx-padding: 7; -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-border-width: 1; } " +
                ".mods-link-panel { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-background-radius: 10; -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-border-radius: 10; -fx-padding: 10; } " +
                ".mods-link-preview { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-background-radius: 8; -fx-padding: 10; } " +
                ".mods-preview-labels .label:first-child { -fx-text-fill: " + Colors.TEXT_PRIMARY + "; -fx-font-weight: bold; } " +
                ".mods-icon-placeholder { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-text-fill: " + Colors.TEXT_SECONDARY + "; -fx-alignment: center; -fx-background-radius: 12; } " +
                ".mods-local-card { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-background-radius: 8; -fx-padding: 8; } " +
                ".mods-delete-button { -fx-background-color: transparent; -fx-padding: 7; -fx-background-radius: 8; } " +
                ".mods-delete-button:hover { -fx-background-color: " + Colors.BUTTON_DANGER + "; } " +
                ".mods-dialog-text { -fx-text-fill: " + Colors.TEXT_PRIMARY + "; } " +
                ".mods-overlay-host { -fx-background-color: " + Colors.OVERLAY + "; } " +
                ".mods-overlay-card { -fx-background-color: " + Colors.BG_SECONDARY + "; -fx-background-radius: 10; -fx-border-color: " + Colors.BORDER_COLOR + "; -fx-border-radius: 10; } " +
                ".mods-detail-install-block { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-background-radius: 8; -fx-padding: 10; } " +
                ".mods-gallery-placeholder { -fx-background-color: " + Colors.BG_TERTIARY + "; -fx-background-radius: 10; } " +
                ".mods-preview-labels > .label:first-child { -fx-text-fill: " + Colors.TEXT_PRIMARY + "; -fx-font-weight: bold; } " +
                ".mods-dialog-text { -fx-text-fill: " + Colors.TEXT_PRIMARY + "; } " +

                "/* Settings window specific styles */ " +
                ".settings-layout { -fx-background-color: " + Colors.BG_PRIMARY + "; -fx-padding: 25; } " +
                ".settings-section { " +
                "-fx-background-color: " + Colors.BG_SECONDARY + "; " +
                "-fx-border-color: " + Colors.BORDER_COLOR + "; " +
                "-fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 12; } " +
                ".settings-title { -fx-font-size: " + Sizes.FONT_HEADER + "px; -fx-font-weight: bold; -fx-text-fill: " + Colors.ACCENT_COLOR + "; } " +
                ".settings-section-title { -fx-text-fill: " + Colors.SUCCESS_COLOR + "; -fx-font-weight: bold; -fx-font-size: 13px; } " +
                ".settings-desc { -fx-text-fill: " + Colors.TEXT_SECONDARY + "; -fx-font-size: 11px; } " +
                ".settings-close { -fx-font-size: 13px; -fx-font-weight: bold; -fx-background-color: " + Colors.BUTTON_PRIMARY + "; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 5; } " +
                ".settings-clean-btn { -fx-background-color: " + Colors.ERROR_COLOR + "; -fx-text-fill: white; -fx-background-radius: 6; -fx-cursor: hand; } ";
    }

    // ==========================================
    // ПРИМЕНЕНИЕ
    // ==========================================
    public static void applyTheme(Scene scene) {
        scene.getStylesheets().clear();
        // Заменяем пробелы на %20 для корректной работы Data URL в JavaFX
        String css = buildThemeCSS().replace(" ", "%20");
        scene.getStylesheets().add("data:text/css," + css);
        LogService.info("[Themes] Тема интерфейса успешно применена");
    }

    // Alias для обратной совместимости
    public static void applyDarkTheme(Scene scene) {
        applyTheme(scene);
    }
}