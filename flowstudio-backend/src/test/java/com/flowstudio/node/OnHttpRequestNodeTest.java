package com.flowstudio.node;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URL;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class OnHttpRequestNodeTest {

    @Autowired private OnHttpRequestNode node;

    private TestNodeContext lastCtx;

    @AfterEach
    void cleanup() throws Exception {
        if (lastCtx != null) {
            for (Trigger t : lastCtx.getTriggers()) {
                try { t.stop(); } catch (Exception ignore) {}
            }
        }
        lastCtx = null;
    }

    @Test
    void schema_metadata() {
        NodeSchema s = node.getSchema();
        assertEquals("Trigger", s.getCategory());
        assertEquals(0, s.getInputs().size());
        assertEquals(2, s.getProperties().size());
    }

    @Test
    void post_fires_emit_with_parsed_json_body() throws Exception {
        int port = findFreePort();
        Map<String, Object> props = new HashMap<>();
        props.put("port", port);
        props.put("path", "/test-trigger");

        AtomicReference<Map<String, Object>> captured = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);

        lastCtx = new TestNodeContext("g1", "n1", props);
        node.execute(lastCtx, Collections.<String, Object>emptyMap(), out -> {
            captured.set(out);
            latch.countDown();
        });

        int responseCode = postJson("http://127.0.0.1:" + port + "/test-trigger",
                "{\"ceid\":1234,\"lotId\":\"LOT-A\"}");

        assertEquals(200, responseCode);
        assertTrue(latch.await(2, TimeUnit.SECONDS), "emit was not fired");
        Map<String, Object> body = captured.get();
        assertNotNull(body);
        assertEquals(1234, body.get("ceid"));
        assertEquals("LOT-A", body.get("lotId"));
    }

    @Test
    void non_json_body_is_passed_as_raw() throws Exception {
        int port = findFreePort();
        Map<String, Object> props = new HashMap<>();
        props.put("port", port);
        props.put("path", "/raw");

        AtomicReference<Map<String, Object>> captured = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);

        lastCtx = new TestNodeContext("g1", "n1", props);
        node.execute(lastCtx, Collections.<String, Object>emptyMap(), out -> {
            captured.set(out);
            latch.countDown();
        });

        postJson("http://127.0.0.1:" + port + "/raw", "not-json-at-all");
        assertTrue(latch.await(2, TimeUnit.SECONDS));
        assertEquals("not-json-at-all", captured.get().get("raw"));
    }

    @Test
    void stop_trigger_releases_port() throws Exception {
        int port = findFreePort();
        Map<String, Object> props = new HashMap<>();
        props.put("port", port);
        props.put("path", "/once");

        TestNodeContext ctx = new TestNodeContext("g1", "n1", props);
        node.execute(ctx, Collections.<String, Object>emptyMap(), out -> {});
        assertEquals(1, ctx.getTriggers().size());

        // Stop the trigger
        ctx.getTriggers().get(0).stop();
        Thread.sleep(100);

        // Now the port should be free — we should be able to bind it
        try (ServerSocket s = new ServerSocket(port)) {
            assertEquals(port, s.getLocalPort());
        }
    }

    private static int postJson(String url, String body) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes("UTF-8"));
            }
            return conn.getResponseCode();
        } finally {
            conn.disconnect();
        }
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }
}
