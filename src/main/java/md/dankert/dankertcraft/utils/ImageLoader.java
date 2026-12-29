package md.dankert.dankertcraft.utils;

import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Central image loader with WebP support, disk cache and bounded concurrency. */
public final class ImageLoader {
    private static final ImageLoader INSTANCE = new ImageLoader();
    public static ImageLoader getInstance() { return INSTANCE; }

    private final ExecutorService pool;
    private final File cacheDirectory;
    private final Map<String, Image> memory = new LinkedHashMap<>(150, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Image> eldest) { return size() > 150; }
    };
    private final Map<String, Boolean> warnedUrls = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) { return size() > 500; }
    };

    private ImageLoader() {
        AtomicInteger number = new AtomicInteger();
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "DanKert-Image-" + number.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
        pool = Executors.newFixedThreadPool(4, factory);
        cacheDirectory = new File(SystemContext.getWorkingDirectory(), "cache/images");
        try { Files.createDirectories(cacheDirectory.toPath()); } catch (IOException ignored) { }
    }

    public Future<?> load(String url, int width, int height, ImageView target, Runnable onError) {
        return load(url, width, height, target, null, onError);
    }

    public Future<?> load(String url, int width, int height, ImageView target, Consumer<Image> onSuccess, Runnable onError) {
        if (target == null) return null;
        if (url == null || url.isBlank()) {
            Platform.runLater(onError == null ? () -> { } : onError);
            return null;
        }
        String key = sha1(url) + "-" + width + "x" + height;
        synchronized (memory) {
            Image cached = memory.get(key);
            if (cached != null) {
                Platform.runLater(() -> target.setImage(cached));
                return null;
            }
        }
        final String requestedUrl = url;
        return pool.submit(() -> {
            try {
                Image loadedImage = readCachedImage(url, width, height);
                final Image finalImage = loadedImage == null
                        ? downloadAndDecode(url, width, height)
                        : loadedImage;
                if (finalImage == null) throw new IOException("Image decoder returned null");
                synchronized (memory) { memory.put(key, finalImage); }
                Platform.runLater(() -> {
                    if (target.getScene() != null || target.isManaged() || onSuccess != null) {
                        target.setImage(finalImage);
                        if (onSuccess != null) onSuccess.accept(finalImage);
                    }
                });
            } catch (Exception error) {
                warnOnce(requestedUrl, error);
                if (onError != null) Platform.runLater(onError);
            }
        });
    }

    public void cancel(Future<?> future) {
        if (future != null) future.cancel(true);
    }

    public Image loadEmbedded(File jar, String iconPath) {
        if (jar == null || iconPath == null || iconPath.isBlank()) return null;
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar)) {
            java.util.zip.ZipEntry entry = zip.getEntry(iconPath);
            if (entry == null) return null;
            try (InputStream input = zip.getInputStream(entry)) {
                byte[] bytes = input.readAllBytes();
                Image fx = new Image(new ByteArrayInputStream(bytes), 64, 64, true, true);
                if (!fx.isError()) return fx;
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
                return image == null ? null : SwingFXUtils.toFXImage(image, null);
            }
        } catch (Exception error) {
            warnOnce("jar:" + jar.getAbsolutePath() + "!" + iconPath, error);
            return null;
        }
    }

    private Image readCachedImage(String url, int width, int height) throws IOException {
        File file = cacheFile(url);
        if (!file.isFile() || file.length() == 0) return null;
        try {
            Image image = new Image(file.toURI().toString(), width > 0 ? width * 2d : 0,
                    height > 0 ? height * 2d : 0, true, true);
            if (!image.isError()) return image;
        } catch (RuntimeException ignored) {
            // ImageIO fallback below
        }
        try {
            BufferedImage decoded = ImageIO.read(file);
            if (decoded == null) {
                Files.deleteIfExists(file.toPath());
                return null;
            }
            BufferedImage scaled = scale(decoded, width * 2, height * 2);
            return SwingFXUtils.toFXImage(scaled, null);
        } catch (Exception error) {
            try { Files.deleteIfExists(file.toPath()); } catch (Exception ignored) { }
            return null;
        }
    }

    private Image downloadAndDecode(String url, int width, int height) throws IOException {
        File target = cacheFile(url);
        IOException last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(url).openConnection();
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(20000);
                connection.setInstanceFollowRedirects(true);
                connection.setRequestProperty("User-Agent", "DanKertCraft/1.0");
                int status = connection.getResponseCode();
                if (status == 429) {
                    long pause = parseRetryAfter(connection.getHeaderField("Retry-After"));
                    connection.disconnect();
                    sleepQuietly(pause);
                    continue;
                }
                if (status != 200) throw new IOException("HTTP " + status);
                String contentType = connection.getContentType();
                if (contentType != null && contentType.toLowerCase().contains("image/svg")) {
                    throw new IOException("SVG image skipped");
                }
                byte[] bytes;
                try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                    bytes = output.toByteArray();
                }
                if (bytes.length == 0) throw new IOException("Empty image response");

                Image fx = new Image(new ByteArrayInputStream(bytes), width > 0 ? width * 2d : 0,
                        height > 0 ? height * 2d : 0, true, true);
                BufferedImage decoded = null;
                if (fx.isError()) decoded = ImageIO.read(new ByteArrayInputStream(bytes));
                if (fx.isError() && decoded == null) throw new IOException("Unsupported or damaged image");

                File part = new File(target.getParentFile(), target.getName() + "." + attempt + ".part");
                Files.write(part.toPath(), bytes);
                try (InputStream validation = Files.newInputStream(part.toPath())) {
                    BufferedImage validated = ImageIO.read(validation);
                    if (validated == null && fx.isError()) throw new IOException("Image validation failed");
                }
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);

                if (decoded != null) {
                    BufferedImage scaled = scale(decoded, width * 2, height * 2);
                    return SwingFXUtils.toFXImage(scaled, null);
                }
                return fx;
            } catch (IOException error) {
                last = error;
                if ("SVG image skipped".equals(error.getMessage())) break;
                if (attempt < 3) sleepQuietly(attempt);
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
        throw last == null ? new IOException("Image download failed") : last;
    }

    private static BufferedImage scale(BufferedImage source, int width, int height) {
        if (width <= 0 || height <= 0) return source;
        double sx = Math.min(1d, (double) width / source.getWidth());
        double sy = Math.min(1d, (double) height / source.getHeight());
        double scale = Math.min(sx, sy);
        int resultWidth = Math.max(1, (int) (source.getWidth() * scale));
        int resultHeight = Math.max(1, (int) (source.getHeight() * scale));
        BufferedImage result = new BufferedImage(resultWidth, resultHeight, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D graphics = result.createGraphics();
        graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(source, 0, 0, resultWidth, resultHeight, null);
        graphics.dispose();
        return result;
    }

    private File cacheFile(String url) { return new File(cacheDirectory, sha1(url) + ".img"); }

    private void warnOnce(String url, Exception error) {
        synchronized (warnedUrls) {
            if (warnedUrls.containsKey(url)) return;
            warnedUrls.put(url, Boolean.TRUE);
        }
        LogService.warn("Could not load image " + url + ": " + error.getMessage());
    }

    private static long parseRetryAfter(String value) {
        try { return Math.max(1, Math.min(30, Long.parseLong(value))); } catch (Exception ignored) { return 2; }
    }

    private static void sleepQuietly(long seconds) {
        try { Thread.sleep(seconds * 1000L); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }

    private static String sha1(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] bytes = digest.digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte valueByte : bytes) out.append(String.format("%02x", valueByte));
            return out.toString();
        } catch (Exception error) { return Integer.toHexString(value.hashCode()); }
    }
}
