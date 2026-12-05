package cs_26_sw_3_10.P3Project.platform.sms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

/**
 * Afsendelse til GatewayAPI. I stedet for den rigtige GatewayAPI svarer en lille lokal server,
 * så testen kan se, præcis hvad der sendes, og der sendes ingen rigtige SMS'er.
 */
class GatewayApiSmsSenderTest {

    private HttpServer server;
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private final AtomicReference<String> contentType = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(202);
    private String url;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/mobile/single", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            byte[] answer = "{\"msg_id\":\"1\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status.get(), answer.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(answer);
            }
        });
        server.start();
        url = "http://127.0.0.1:" + server.getAddress().getPort() + "/mobile/single";
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void sendsJsonWithTokenAndNumber() throws SmsException {
        new GatewayApiSmsSender(url, "test-token", "TinasKST")
            .send(4520112233L, "Hej Anna. Husk din tid", "aftale-1");

        assertEquals("Token test-token", authorization.get());
        assertTrue(contentType.get().startsWith("application/json"));
        assertEquals("{\"sender\":\"TinasKST\",\"message\":\"Hej Anna. Husk din tid\","
            + "\"recipient\":4520112233,\"reference\":\"aftale-1\"}", body.get());
    }

    @Test
    void specialCharactersAreEscaped() {
        assertEquals("\"Søren \\\"Bo\\\"\\nlinje 2 \\\\ slut\"", GatewayApiSmsSender.json("Søren \"Bo\"\nlinje 2 \\ slut"));
        assertEquals("\"\\u0001\"", GatewayApiSmsSender.json("\u0001"));
    }

    @Test
    void errorFromGatewayApiIsReported() {
        status.set(401);

        SmsException e = assertThrows(SmsException.class,
            () -> new GatewayApiSmsSender(url, "forkert-token", "TinasKST").send(4520112233L, "Hej", "aftale-1"));
        assertTrue(e.getMessage().contains("401"), e.getMessage());
    }

    @Test
    void unreachableServerIsReported() {
        server.stop(0);

        assertThrows(SmsException.class,
            () -> new GatewayApiSmsSender(url, "test-token", "TinasKST").send(4520112233L, "Hej", "aftale-1"));
    }
}
