package md.dankert.dankertcraft.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;

public class NetworkServiceTest {
    @Test
    public void sha1MismatchRemovesInvalidTargetAndPartialFile() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/artifact", exchange -> {
            byte[] body = "not-the-expected-content".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) { output.write(body); }
        });
        server.start();
        Path directory = Files.createTempDirectory("network-sha1-failure");
        Path target = directory.resolve("artifact.jar");
        Files.writeString(target, "already-corrupt");
        try {
            NetworkService.downloadFile("http://127.0.0.1:" + server.getAddress().getPort() + "/artifact",
                    target.toString(), "0000000000000000000000000000000000000000", "SHA-1", null, null);
            fail("Expected SHA-1 mismatch");
        } catch (java.io.IOException mismatch) {
            assertTrue(mismatch.getMessage().contains("SHA-1"));
        } finally {
            server.stop(0);
        }
        assertFalse(Files.exists(target));
        try (var files = Files.list(directory)) {
            assertFalse(files.anyMatch(path -> path.getFileName().toString().endsWith(".part")));
        }
    }
}
