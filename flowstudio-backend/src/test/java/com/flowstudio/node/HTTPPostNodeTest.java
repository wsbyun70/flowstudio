package com.flowstudio.node;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class HTTPPostNodeTest {

    @Autowired private HTTPPostNode node;

    private HttpServer server;
    private int port;
    private AtomicReference<String> receivedBody;
    private AtomicReference<String> receivedAuth;

    @BeforeEach
    void startEchoServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();
        receivedBody = new AtomicReference<>();
        receivedAuth = new AtomicReference<>();

        server.createContext("/echo", exchange -> {
            receivedBody.set(readBody(exchange));
            receivedAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] resp = "{\"ok\":true}".getBytes();
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        if (server != null) server.stop(0);
    }

    @Test
    void posts_input_as_json_and_returns_status() {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("ceid", 1234);
        input.put("rptid", 5678);

        Map<String, Object> props = new HashMap<>();
        props.put("url", "http://127.0.0.1:" + port + "/echo");

        Map<String, Object>[] captured = new Map[1];
        node.execute(new TestNodeContext(props), input, out -> captured[0] = out);

        assertNotNull(captured[0]);
        assertEquals(200, captured[0].get("status"));
        assertEquals("{\"ok\":true}", captured[0].get("response"));

        String body = receivedBody.get();
        assertNotNull(body);
        assertTrue(body.contains("\"ceid\":1234"));
        assertTrue(body.contains("\"rptid\":5678"));
    }

    @Test
    void sends_custom_headers() {
        Map<String, Object> headers = new HashMap<>();
        headers.put("Authorization", "Bearer secret123");

        Map<String, Object> props = new HashMap<>();
        props.put("url", "http://127.0.0.1:" + port + "/echo");
        props.put("headers", headers);

        node.execute(new TestNodeContext(props), new HashMap<>(), out -> {});

        assertEquals("Bearer secret123", receivedAuth.get());
    }

    @Test
    void empty_url_skips_silently() {
        Map<String, Object> props = new HashMap<>();
        props.put("url", "");

        Map<String, Object>[] captured = new Map[1];
        node.execute(new TestNodeContext(props), new HashMap<>(), out -> captured[0] = out);

        assertNull(captured[0]);
        assertNull(receivedBody.get());
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        int n;
        while ((n = exchange.getRequestBody().read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        return out.toString("UTF-8");
    }
}
