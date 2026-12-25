package md.dankert.dankertcraft.utils;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;

/**
 * NetworkService — объединяет FileDownloadHelper, Downloader и FileIntegrityChecker
 * Центральная точка для всех сетевых операций (скачиваний и проверок целостности).
 */
public class NetworkService {
    private static final Set<HttpURLConnection> ACTIVE_DOWNLOADS = ConcurrentHashMap.newKeySet();

    public interface ProgressListener {
        void onProgress(long downloaded, long total);
    }

    public static void cancelActiveDownloads() {
        for (HttpURLConnection connection : ACTIVE_DOWNLOADS) connection.disconnect();
    }

    public static void downloadFile(String url, String destination) throws IOException {
        downloadFile(url, destination, (ProgressListener) null);
    }

    public static void downloadFile(String url, String destination, ProgressListener listener) throws IOException {
        downloadFile(url, destination, null, listener);
    }

    public static void downloadFile(String url, String destination, String expectedSha1,
                                   ProgressListener listener) throws IOException {
        downloadFile(url, destination, expectedSha1, "SHA-1", listener);
    }

    public static void downloadFile(String url, String destination, String expectedHash,
                                   String hashAlgorithm, ProgressListener listener) throws IOException {
        File target = new File(destination);
        File parent = target.getParentFile();
        if (parent != null) Files.createDirectories(parent.toPath());
        Path destinationPath = target.toPath();
        Path partPath = destinationPath.resolveSibling(target.getName() + "."
                + Thread.currentThread().getId() + "." + UUID.randomUUID() + ".part");
        IOException lastError = null;

        try {
            for (int attempt = 1; attempt <= 3; attempt++) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Загрузка прервана");
                try {
                    downloadAttempt(url, destinationPath, partPath, expectedHash, hashAlgorithm, listener);
                    return;
                } catch (IOException e) {
                    lastError = e;
                    Files.deleteIfExists(partPath);
                    if (!isRetryable(e) || attempt == 3) throw e;

                    long delaySeconds = 1L << (attempt - 1);
                    LogService.warn("[NetworkService] Ошибка загрузки, повтор через "
                            + delaySeconds + " с: " + e.getMessage());
                    try {
                        Thread.sleep(delaySeconds * 1000L);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Загрузка прервана", interrupted);
                    }
                }
            }
            throw lastError;
        } finally {
            Files.deleteIfExists(partPath);
        }
    }

    private static void downloadAttempt(String originalUrl, Path destination, Path partPath,
                                        String expectedHash, String hashAlgorithm,
                                        ProgressListener listener) throws IOException {
        HttpURLConnection conn = null;
        try {
            URL currentUrl = new URL(originalUrl);
            int redirects = 0;
            while (true) {
                conn = (HttpURLConnection) currentUrl.openConnection();
                ACTIVE_DOWNLOADS.add(conn);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(30000);
                conn.setInstanceFollowRedirects(false);
                conn.setRequestProperty("User-Agent", "DanKertCraft/1.0");
                int responseCode = conn.getResponseCode();

                if (responseCode == HttpURLConnection.HTTP_MOVED_PERM
                        || responseCode == HttpURLConnection.HTTP_MOVED_TEMP
                        || responseCode == HttpURLConnection.HTTP_SEE_OTHER
                        || responseCode == 307 || responseCode == 308) {
                    String location = conn.getHeaderField("Location");
                    ACTIVE_DOWNLOADS.remove(conn);
                    conn.disconnect();
                    conn = null;
                    if (location == null || redirects++ >= 10) {
                        throw new HttpStatusIOException("Слишком много редиректов или отсутствует Location", 0);
                    }
                    currentUrl = new URL(currentUrl, location);
                    continue;
                }

                if (responseCode != HttpURLConnection.HTTP_OK) {
                    throw new HttpStatusIOException("Ошибка при скачивании: HTTP " + responseCode, responseCode);
                }

                long totalSize = conn.getContentLengthLong();
                long downloaded = 0;
                try (InputStream input = conn.getInputStream();
                     OutputStream output = Files.newOutputStream(partPath)) {
                    byte[] buffer = new byte[8192];
                    int bytesRead;
                    while ((bytesRead = input.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted()) {
                            throw new IOException("Загрузка прервана");
                        }
                        output.write(buffer, 0, bytesRead);
                        downloaded += bytesRead;
                        if (listener != null && totalSize > 0) listener.onProgress(downloaded, totalSize);
                    }
                }

                if (totalSize >= 0 && downloaded != totalSize) {
                    throw new IOException("Размер загруженного файла не совпадает: ожидалось "
                            + totalSize + ", получено " + downloaded);
                }
                if (expectedHash != null && !expectedHash.trim().isEmpty()) {
                    String algorithm = hashAlgorithm == null || hashAlgorithm.trim().isEmpty()
                            ? "SHA-1" : hashAlgorithm.trim();
                    String actualHash = calculateHash(partPath.toFile(), algorithm);
                    if (!actualHash.equalsIgnoreCase(expectedHash.trim())) {
                        throw new HashMismatchIOException(algorithm + " файла не совпадает: ожидалось "
                                + expectedHash + ", получено " + actualHash);
                    }
                }

                try {
                    Files.move(partPath, destination, StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException atomicMoveError) {
                    try {
                        Files.move(partPath, destination, StandardCopyOption.REPLACE_EXISTING);
                    } catch (IOException fallbackMoveError) {
                        fallbackMoveError.addSuppressed(atomicMoveError);
                        throw fallbackMoveError;
                    }
                }
                return;
            }
        } finally {
            if (conn != null) {
                ACTIVE_DOWNLOADS.remove(conn);
                conn.disconnect();
            }
        }
    }

    private static boolean isRetryable(IOException error) {
        if (Thread.currentThread().isInterrupted()) return false;
        if (error instanceof HashMismatchIOException) return false;
        if (error instanceof HttpStatusIOException) {
            int code = ((HttpStatusIOException) error).statusCode;
            return code == 429 || code >= 500 && code <= 599;
        }
        return true;
    }

    private static final class HttpStatusIOException extends IOException {
        private final int statusCode;

        private HttpStatusIOException(String message, int statusCode) {
            super(message);
            this.statusCode = statusCode;
        }
    }

    private static final class HashMismatchIOException extends IOException {
        private HashMismatchIOException(String message) {
            super(message);
        }
    }

    public static String downloadToString(String url) throws IOException {
        byte[] bytes = downloadToBytes(url);
        return new String(bytes, "UTF-8");
    }

    public static byte[] downloadToBytes(String url) throws IOException {
        LogService.info("[NetworkService] Получаем данные: " + url);
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        conn.setRequestProperty("User-Agent", "DanKertCraft/1.0");
        conn.connect();

        if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
            throw new IOException("Ошибка при получении данных: " + conn.getResponseCode());
        }

        try (InputStream is = conn.getInputStream();
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = is.read(buffer)) != -1) {
                baos.write(buffer, 0, bytesRead);
            }
            return baos.toByteArray();
        } finally {
            conn.disconnect();
        }
    }

    public static boolean downloadAndVerifyHash(String url, String dest, String expectedHash) throws IOException {
        return downloadAndVerifyHash(url, dest, expectedHash, null);
    }

    public static boolean downloadAndVerifyHash(String url, String dest, String expectedHash, ProgressListener listener) throws IOException {
        downloadFile(url, dest, listener);
        File file = new File(dest);
        if (!file.exists()) return false;
        String calculated = calculateSHA1(file);
        boolean valid = calculated.equalsIgnoreCase(expectedHash);
        if (!valid) {
            LogService.error("[NetworkService] ✗ Ошибка проверки хеша: ожидалось " + expectedHash + ", получено " + calculated);
            file.delete();
        }
        return valid;
    }

    public static boolean verifyFileByHash(File file, String expectedHash) {
        try {
            if (file == null || !file.exists()) return false;
            String calculated = calculateSHA1(file);
            return calculated.equalsIgnoreCase(expectedHash);
        } catch (IOException e) {
            LogService.error("[NetworkService] Ошибка при проверке хеша файла: " + e.getMessage());
            return false;
        }
    }

    public static String calculateSHA1(File file) throws IOException {
        return calculateHash(file, "SHA-1");
    }

    private static String calculateHash(File file, String algorithm) throws IOException {
        java.security.MessageDigest md;
        try {
            md = java.security.MessageDigest.getInstance(algorithm);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(algorithm + " алгоритм не доступен", e);
        }
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = fis.read(buffer)) != -1) {
                md.update(buffer, 0, bytesRead);
            }
        }
        byte[] digest = md.digest();
        StringBuilder sb = new StringBuilder();
        for (byte b : digest) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    public static boolean isValid(File file, long expectedSize, String expectedHash) {
        try {
            if (file == null || !file.exists()) return false;
            if (file.length() != expectedSize) return false;
            String calculated = calculateSHA1(file);
            return calculated.equalsIgnoreCase(expectedHash);
        } catch (IOException e) {
            LogService.error("[NetworkService] Ошибка при проверке целостности: " + e.getMessage());
            return false;
        }
    }
}
