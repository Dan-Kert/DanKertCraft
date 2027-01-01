package md.dankert.dankertcraft.utils;

import javafx.application.HostServices;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;

import java.awt.Desktop;
import java.net.URI;
import java.util.Locale;
import md.dankert.dankertcraft.utils.LogService;

/** Central external-link opener with HostServices, Desktop and OS fallbacks. */
public final class ExternalLink {
    private ExternalLink() { }

    public static void open(HostServices hostServices, String address, Runnable onCopied) {
        if (address == null) return;
        String value = address.trim();
        try {
            URI uri = URI.create(value);
            String scheme = uri.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) return;
            new Thread(() -> {
                boolean opened = false;
                if (hostServices != null) {
                    try { hostServices.showDocument(uri.toString()); opened = true; }
                    catch (Exception ignored) { }
                }
                if (!opened) {
                    try {
                        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                            Desktop.getDesktop().browse(uri); opened = true;
                        }
                    } catch (Exception error) { LogService.warn("[ExternalLink] Не удалось открыть или проверить внешнюю ссылку: " + value, error); }
                }
                if (!opened) opened = runOsCommand(uri);
                if (!opened) {
                    try {
                        ClipboardContent content = new ClipboardContent();
                        content.putString(uri.toString());
                        Clipboard.getSystemClipboard().setContent(content);
                        if (onCopied != null) javafx.application.Platform.runLater(onCopied);
                    } catch (Exception ignored) { }
                }
            }, "DanKert-ExternalLink").start();
        } catch (Exception ignored) { }
    }

    private static boolean runOsCommand(URI uri) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        ProcessBuilder builder;
        if (os.contains("linux")) builder = new ProcessBuilder("xdg-open", uri.toString());
        else if (os.contains("mac")) builder = new ProcessBuilder("open", uri.toString());
        else if (os.contains("win")) builder = new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", uri.toString());
        else return false;
        try { builder.redirectErrorStream(true).start(); return true; } catch (Exception error) { return false; }
    }
}
