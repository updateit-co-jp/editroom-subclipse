/* SPDX-License-Identifier: EPL-1.0 */
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

/** HTTPS over loopback, exclusively for the isolated Eclipse provisioning fixture. */
class LocalP2HttpsServer {
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]).toRealPath();
        char[] pass = "changeit".toCharArray(); // ephemeral CI key only
        var store = KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(Path.of(args[1]))) {
            store.load(input, pass);
        }
        var keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, pass);
        var tls = SSLContext.getInstance("TLS");
        tls.init(keys.getKeyManagers(), null, null);

        var server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(tls));
        server.createContext("/", request -> {
            try (request) {
                String method = request.getRequestMethod();
                if (!method.equals("GET") && !method.equals("HEAD")) {
                    request.sendResponseHeaders(405, -1);
                    return;
                }
                Path file = root.resolve(request.getRequestURI().getPath().substring(1)).normalize();
                if (!file.startsWith(root) || !Files.isRegularFile(file) || !file.toRealPath().startsWith(root)) {
                    request.sendResponseHeaders(404, -1);
                    return;
                }
                long length = Files.size(file);
                request.getResponseHeaders().set("Content-Length", Long.toString(length));
                if (method.equals("HEAD")) {
                    request.sendResponseHeaders(200, -1);
                    return;
                }
                request.sendResponseHeaders(200, length);
                try (OutputStream out = request.getResponseBody()) {
                    Files.copy(file, out);
                }
            }
        });
        server.start();
        Files.writeString(Path.of(args[2]), Integer.toString(server.getAddress().getPort()));
    }
}
