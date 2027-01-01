package md.dankert.dankertcraft.utils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Locale;

/** Central point for network downloads and file integrity checks. */
public final class NetworkService {
    private static final Set<HttpURLConnection> ACTIVE_DOWNLOADS = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<CancellationToken, Set<HttpURLConnection>> SCOPED_DOWNLOADS = new ConcurrentHashMap<>();

    private NetworkService() { }

    public interface CancellationToken {
        boolean isCancelled();
        default void addDownloadedBytes(long count) { }
    }

    public interface ProgressListener {
        void onProgress(long downloaded, long total);
    }

    public static void cancelActiveDownloads() {
        for (HttpURLConnection connection : ACTIVE_DOWNLOADS) connection.disconnect();
    }

    public static void cancelDownloads(CancellationToken token) {
        if (token == null) return;
        Set<HttpURLConnection> connections = SCOPED_DOWNLOADS.get(token);
        if (connections != null) {
            for (HttpURLConnection connection : connections) connection.disconnect();
        }
    }

    public static void downloadFile(String url, String destination) throws IOException {
        downloadFile(url, destination, (ProgressListener) null);
    }

    public static void downloadFile(String url, String destination, ProgressListener listener) throws IOException {
        downloadFile(url, destination, null, "SHA-1", listener, null);
    }

    public static void downloadFile(String url, String destination, String expectedSha1,
                                    ProgressListener listener) throws IOException {
        downloadFile(url, destination, expectedSha1, "SHA-1", listener, null);
    }

    public static void downloadFile(String url, String destination, String expectedSha1,
                                    ProgressListener listener, CancellationToken token) throws IOException {
        downloadFile(url, destination, expectedSha1, "SHA-1", listener, token);
    }

    public static void downloadFile(String url, String destination, String expectedHash,
                                    String hashAlgorithm, ProgressListener listener) throws IOException {
        downloadFile(url, destination, expectedHash, hashAlgorithm, listener, null);
    }

    public static void downloadFile(String url, String destination, String expectedHash,
                                    String hashAlgorithm, ProgressListener listener,
                                    CancellationToken token) throws IOException {
        downloadFile(url, destination, expectedHash, hashAlgorithm, listener, token, -1);
    }

    public static void downloadFile(String url, String destination, String expectedHash,
                                    String hashAlgorithm, ProgressListener listener,
                                    CancellationToken token, long maxBytes) throws IOException {
        downloadFile(url, destination, expectedHash, hashAlgorithm, listener, token, maxBytes, null);
    }

    public static void downloadFileOnHost(String url, String destination, String expectedHash,
                                          String hashAlgorithm, CancellationToken token,
                                          String allowedHost) throws IOException {
        downloadFileOnHost(url, destination, expectedHash, hashAlgorithm, null, token, allowedHost);
    }

    public static void downloadFileOnHost(String url, String destination, String expectedHash,
                                          String hashAlgorithm, ProgressListener listener,
                                          CancellationToken token, String allowedHost) throws IOException {
        if (allowedHost == null || allowedHost.isBlank()) throw new IllegalArgumentException(LanguageStrings.get("loader.network.host.required"));
        downloadFile(url, destination, expectedHash, hashAlgorithm, listener, token, -1, allowedHost);
    }

    private static void downloadFile(String url, String destination, String expectedHash,
                                     String hashAlgorithm, ProgressListener listener,
                                     CancellationToken token, long maxBytes, String allowedHost) throws IOException {
        if (allowedHost != null) {
            URL initial;
            try { initial = new URL(url); }
            catch (java.net.MalformedURLException invalid) {
                throw new IOException(hostPolicyMessage(allowedHost), invalid);
            }
            if (!"https".equalsIgnoreCase(initial.getProtocol()) || !allowedHost.equalsIgnoreCase(initial.getHost())
                    || initial.getUserInfo() != null || (initial.getPort() != -1 && initial.getPort() != 443)) {
                throw new IOException(hostPolicyMessage(allowedHost));
            }
        }
        File target = new File(destination);
        File parent = target.getParentFile();
        if (parent != null) Files.createDirectories(parent.toPath());
        Path destinationPath = target.toPath();
        Path partPath = destinationPath.resolveSibling(target.getName() + "."
                + Thread.currentThread().getId() + "." + UUID.randomUUID() + ".part");
        IOException lastError = null;
        try {
            for (int attempt = 1; attempt <= 3; attempt++) {
                if (Thread.currentThread().isInterrupted() || isCancelled(token)) {
                    throw new CancelledIOException(LanguageStrings.get("loader.network.cancelled"));
                }
                try {
                        downloadAttempt(url, destinationPath, partPath, expectedHash, hashAlgorithm, listener,
                            token, maxBytes, allowedHost);
                    return;
                } catch (IOException e) {
                    lastError = e;
                    Files.deleteIfExists(partPath);
                    if (!isRetryable(e, token) || attempt == 3) {
                        if (e instanceof HashMismatchIOException && expectedHash != null && target.isFile()) {
                            String existingHash = calculateHash(target, hashAlgorithm == null || hashAlgorithm.isBlank()
                                    ? "SHA-1" : hashAlgorithm);
                            if (!existingHash.equalsIgnoreCase(expectedHash.trim())) Files.deleteIfExists(destinationPath);
                        }
                        throw e;
                    }
                    long delaySeconds = 1L << (attempt - 1);
                    LogService.warn("[NetworkService] Ошибка загрузки, повтор через "
                            + delaySeconds + " с: " + e.getMessage());
                    long delayMillis = delaySeconds * 1000L;
                    long deadline = System.nanoTime() + delayMillis * 1_000_000L;
                    while (System.nanoTime() < deadline) {
                        if (Thread.currentThread().isInterrupted() || isCancelled(token)) {
                            throw new CancelledIOException("Загрузка прервана");
                        }
                        long remainingMillis = (deadline - System.nanoTime()) / 1_000_000L;
                        if (remainingMillis > 0) {
                            try {
                                Thread.sleep(Math.min(100L, remainingMillis));
                            } catch (InterruptedException interrupted) {
                                Thread.currentThread().interrupt();
                                throw new CancelledIOException("Загрузка прервана");
                            }
                        }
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
                                        ProgressListener listener, CancellationToken token,
                                        long maxBytes, String allowedHost) throws IOException {
        HttpURLConnection connection = null;
        try {
            URL currentUrl = new URL(originalUrl);
            int redirects = 0;
            while (true) {
                connection = (HttpURLConnection) currentUrl.openConnection();
                register(connection, token);
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(30000);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("User-Agent", "DanKertCraft/1.0");
                int responseCode = connection.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_MOVED_PERM
                        || responseCode == HttpURLConnection.HTTP_MOVED_TEMP
                        || responseCode == HttpURLConnection.HTTP_SEE_OTHER
                        || responseCode == 307 || responseCode == 308) {
                    String location = connection.getHeaderField("Location");
                    unregister(connection, token);
                    connection.disconnect();
                    connection = null;
                    if (location == null || redirects++ >= 10) {
                        throw new HttpStatusIOException(LanguageStrings.get("loader.network.redirects.exceeded"), 0);
                    }
                    URL nextUrl = new URL(currentUrl, location);
                    if (allowedHost != null && (!"https".equalsIgnoreCase(nextUrl.getProtocol())
                            || !allowedHost.equalsIgnoreCase(nextUrl.getHost())
                            || nextUrl.getUserInfo() != null
                            || (nextUrl.getPort() != -1 && nextUrl.getPort() != 443))) {
                        throw new HttpStatusIOException(hostPolicyMessage(allowedHost), 0);
                    }
                    if ("https".equalsIgnoreCase(currentUrl.getProtocol())
                            && !"https".equalsIgnoreCase(nextUrl.getProtocol())) {
                        throw new HttpStatusIOException(LanguageStrings.get("loader.network.https.downgrade"), 0);
                    }
                    currentUrl = nextUrl;
                    continue;
                }
                if (responseCode != HttpURLConnection.HTTP_OK) {
                        throw new HttpStatusIOException(String.format(Locale.ROOT,
                            LanguageStrings.get("loader.network.http.status"), responseCode), responseCode);
                }

                long expectedSize = connection.getContentLengthLong();
                if (maxBytes > 0 && expectedSize > maxBytes) {
                    throw new HttpStatusIOException(String.format(Locale.ROOT,
                        LanguageStrings.get("loader.network.size.exceeded"), maxBytes), 413);
                }
                long downloaded = 0;
                try (InputStream input = connection.getInputStream(); OutputStream output = Files.newOutputStream(partPath)) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted() || isCancelled(token)) {
                            throw new CancelledIOException(LanguageStrings.get("loader.network.cancelled"));
                        }
                        if (maxBytes > 0 && downloaded + count > maxBytes) {
                            throw new HttpStatusIOException("Загружаемый файл превышает допустимый размер", 413);
                        }
                        output.write(buffer, 0, count);
                        downloaded += count;
                        if (token != null) token.addDownloadedBytes(count);
                        if (listener != null && expectedSize > 0) listener.onProgress(downloaded, expectedSize);
                    }
                }
                if (expectedSize >= 0 && downloaded != expectedSize) {
                        throw new IOException(String.format(Locale.ROOT,
                            LanguageStrings.get("loader.network.size.mismatch"), expectedSize, downloaded));
                }
                if (expectedHash != null && !expectedHash.trim().isEmpty()) {
                    String algorithm = hashAlgorithm == null || hashAlgorithm.trim().isEmpty()
                            ? "SHA-1" : hashAlgorithm.trim();
                    String actual = calculateHash(partPath.toFile(), algorithm);
                    if (!actual.equalsIgnoreCase(expectedHash.trim())) {
                        throw new HashMismatchIOException(String.format(Locale.ROOT,
                            LanguageStrings.get("loader.network.hash.mismatch"), algorithm, expectedHash, actual));
                    }
                }
                moveWithWindowsRetry(partPath, destination, token);
                return;
            }
        } finally {
            if (connection != null) {
                unregister(connection, token);
                connection.disconnect();
            }
        }
    }

    private static void register(HttpURLConnection connection, CancellationToken token) {
        ACTIVE_DOWNLOADS.add(connection);
        if (token != null) {
            SCOPED_DOWNLOADS.computeIfAbsent(token, ignored -> ConcurrentHashMap.newKeySet()).add(connection);
            if (token.isCancelled()) connection.disconnect();
        }
    }

    private static void unregister(HttpURLConnection connection, CancellationToken token) {
        ACTIVE_DOWNLOADS.remove(connection);
        if (token == null) return;
        SCOPED_DOWNLOADS.computeIfPresent(token, (key, connections) -> {
            connections.remove(connection);
            return connections.isEmpty() ? null : connections;
        });
    }

    private static boolean isCancelled(CancellationToken token) {
        return token != null && token.isCancelled();
    }

    private static boolean isRetryable(IOException error, CancellationToken token) {
        if (error instanceof CancelledIOException
                || isCancelled(token)
                || Thread.currentThread().isInterrupted()
            || error instanceof HashMismatchIOException) return false;
        if (error instanceof HttpStatusIOException) {
            int code = ((HttpStatusIOException) error).statusCode;
            return code == 429 || code >= 500 && code <= 599;
        }
        return true;
    }

    private static final class HttpStatusIOException extends IOException {
        private final int statusCode;
        private HttpStatusIOException(String message, int statusCode) { super(message); this.statusCode = statusCode; }
    }

    private static final class HashMismatchIOException extends IOException {
        private HashMismatchIOException(String message) { super(message); }
    }

    public static final class CancelledIOException extends IOException {
        public CancelledIOException(String message) { super(message); }
        public CancelledIOException(String message, Throwable cause) { super(message, cause); }
    }

    public static String downloadToString(String url) throws IOException {
        return new String(downloadToBytes(url), "UTF-8");
    }

    public static String downloadToString(String url, CancellationToken token) throws IOException {
        return new String(downloadToBytes(url, token), "UTF-8");
    }

    public static byte[] downloadToBytes(String url) throws IOException {
        return downloadToBytes(url, null);
    }

    public static byte[] downloadToBytes(String url, CancellationToken token) throws IOException {
        LogService.info("[NetworkService] Получаем данные: " + url);
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        register(connection, token);
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(10000);
        connection.setRequestProperty("User-Agent", "DanKertCraft/1.0");
        try {
            connection.connect();
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("Ошибка при получении данных: " + connection.getResponseCode());
            }
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted() || isCancelled(token))
                        throw new CancelledIOException(LanguageStrings.get("loader.network.cancelled"));
                    output.write(buffer, 0, count);
                }
                return output.toByteArray();
            }
        } finally {
            unregister(connection, token);
            connection.disconnect();
        }
    }

    public static String downloadToStringOnHost(String url, CancellationToken token, String allowedHost) throws IOException {
        return new String(downloadToBytesOnHost(url, token, allowedHost), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static byte[] downloadToBytesOnHost(String url, CancellationToken token, String allowedHost) throws IOException {
        if (allowedHost == null || allowedHost.isBlank()) {
            throw new IllegalArgumentException(LanguageStrings.get("loader.network.host.required"));
        }
        URL current;
        try { current = new URL(url); }
        catch (java.net.MalformedURLException invalid) {
            throw new IOException(hostPolicyMessage(allowedHost), invalid);
        }
        int redirects = 0;
        while (true) {
            if (!"https".equalsIgnoreCase(current.getProtocol()) || !allowedHost.equalsIgnoreCase(current.getHost())
                    || current.getUserInfo() != null || (current.getPort() != -1 && current.getPort() != 443)) {
                throw new IOException(hostPolicyMessage(allowedHost));
            }
            LogService.info("[NetworkService] Получаем данные: " + current);
            HttpURLConnection connection = (HttpURLConnection) current.openConnection();
            register(connection, token);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent", "DanKertCraft/1.0");
            try {
                int status = connection.getResponseCode();
                if (status == HttpURLConnection.HTTP_MOVED_PERM || status == HttpURLConnection.HTTP_MOVED_TEMP
                        || status == HttpURLConnection.HTTP_SEE_OTHER || status == 307 || status == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null || redirects++ >= 10) {
                        throw new IOException(LanguageStrings.get("loader.network.redirects.exceeded"));
                    }
                    current = new URL(current, location);
                    continue;
                }
                if (status != HttpURLConnection.HTTP_OK) throw new IOException(String.format(Locale.ROOT,
                    LanguageStrings.get("loader.network.http.status"), status));
                try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted() || isCancelled(token)) {
                            throw new CancelledIOException(LanguageStrings.get("loader.network.cancelled"));
                        }
                        output.write(buffer, 0, count);
                    }
                    return output.toByteArray();
                }
            } finally {
                unregister(connection, token);
                connection.disconnect();
            }
        }
    }

    private static String hostPolicyMessage(String host) {
        return String.format(Locale.ROOT, LanguageStrings.get("loader.url.rejected"), host);
    }

    public static boolean downloadAndVerifyHash(String url, String destination, String expectedHash) throws IOException {
        return downloadAndVerifyHash(url, destination, expectedHash, null);
    }

    public static boolean downloadAndVerifyHash(String url, String destination, String expectedHash,
                                                ProgressListener listener) throws IOException {
        downloadFile(url, destination, listener);
        File file = new File(destination);
        if (!file.exists()) return false;
        boolean valid = calculateSHA1(file).equalsIgnoreCase(expectedHash);
        if (!valid) {
            LogService.error("[NetworkService] Ошибка проверки хеша: ожидалось " + expectedHash
                    + ", получено " + calculateSHA1(file));
            file.delete();
        }
        return valid;
    }

    public static boolean verifyFileByHash(File file, String expectedHash) {
        try {
            return file != null && file.exists() && calculateSHA1(file).equalsIgnoreCase(expectedHash);
        } catch (IOException e) {
            LogService.error("[NetworkService] Ошибка при проверке хеша файла: " + e.getMessage());
            return false;
        }
    }

    public static String calculateSHA1(File file) throws IOException { return calculateHash(file, "SHA-1"); }

    public static String calculateHash(File file, String algorithm) throws IOException {
        java.security.MessageDigest digest;
        try {
            digest = java.security.MessageDigest.getInstance(algorithm);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(algorithm + " алгоритм не доступен", e);
        }
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        StringBuilder result = new StringBuilder();
        for (byte value : digest.digest()) result.append(String.format("%02x", value));
        return result.toString();
    }

    public static boolean isValid(File file, long expectedSize, String expectedHash) {
        try {
            return file != null && file.exists() && file.length() == expectedSize
                    && calculateSHA1(file).equalsIgnoreCase(expectedHash);
        } catch (IOException e) {
            LogService.error("[NetworkService] Ошибка при проверке целостности: " + e.getMessage());
            return false;
        }
    }

    private static void moveWithWindowsRetry(Path source, Path destination, CancellationToken token) throws IOException {
        IOException lastError = null;
        for (int attempt = 1; attempt <= 5; attempt++) {
            if (Thread.currentThread().isInterrupted() || isCancelled(token)) {
                throw new CancelledIOException("Загрузка прервана");
            }
            try {
                try {
                    Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException atomicError) {
                    Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
                }
                return;
            } catch (IOException error) {
                lastError = error;
                if (!isRetryableMoveError(error)
                        || attempt == 5) throw error;
                try {
                    Thread.sleep(300L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new CancelledIOException("Загрузка прервана");
                }
            }
        }
        throw lastError;
    }

    private static boolean isRetryableMoveError(IOException error) {
        if (error instanceof AccessDeniedException) return true;
        if (error instanceof NoSuchFileException
                || error instanceof FileAlreadyExistsException
                || error instanceof DirectoryNotEmptyException
                || error instanceof NotDirectoryException
                || error instanceof AtomicMoveNotSupportedException) return false;
        return error instanceof FileSystemException;
    }
}
