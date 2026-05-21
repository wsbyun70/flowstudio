package com.flowstudio.node;

import com.flowstudio.hsms.HsmsClient;
import com.flowstudio.hsms.HsmsMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class OnEquipmentMessageNodeTest {

    @Autowired private OnEquipmentMessageNode node;

    @Test
    void schema_metadata() {
        NodeSchema s = node.getSchema();
        assertEquals("Trigger", s.getCategory());
        assertEquals(0, s.getInputs().size());
        assertEquals(1, s.getOutputs().size());
        assertEquals(4, s.getProperties().size());
    }

    @Test
    void hsms_message_matching_stream_function_fires_emit() throws Exception {
        int port = findFreePort();

        Map<String, Object> props = new HashMap<>();
        props.put("port", port);
        props.put("stream", 6);
        props.put("function", 11);
        props.put("sessionId", 0);

        TestNodeContext ctx = new TestNodeContext(props);
        AtomicReference<Map<String, Object>> captured = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);

        node.execute(ctx, Collections.<String, Object>emptyMap(), out -> {
            captured.set(out);
            latch.countDown();
        });

        assertEquals(1, ctx.getTriggers().size(), "trigger should be registered");

        HsmsClient client = new HsmsClient("127.0.0.1", port, (short) 0);
        try {
            client.start();
            assertEquals(HsmsClient.State.SELECTED, client.getState());

            byte[] body = {0x01, 0x02, 0x03, 0x04};
            HsmsMessage msg = new HsmsMessage((short) 0,
                    (byte) 6, (byte) 11, (byte) 0,
                    HsmsMessage.SType_DataMessage,
                    client.nextSystemBytes(), body);
            client.sendDataMessage(msg);

            assertTrue(latch.await(3, TimeUnit.SECONDS),
                    "emit was not fired within 3 seconds");

            Map<String, Object> out = captured.get();
            assertNotNull(out);
            @SuppressWarnings("unchecked")
            Map<String, Object> header = (Map<String, Object>) out.get("header");
            assertEquals(6, header.get("stream"));
            assertEquals(11, header.get("function"));
            assertArrayEquals(body, (byte[]) out.get("body"));
        } finally {
            try { client.close(); } catch (IOException ignore) {}
            try { ctx.getTriggers().get(0).stop(); } catch (Exception ignore) {}
        }
    }

    @Test
    void non_matching_stream_does_not_fire() throws Exception {
        int port = findFreePort();

        Map<String, Object> props = new HashMap<>();
        props.put("port", port);
        props.put("stream", 6);
        props.put("function", 11);
        props.put("sessionId", 0);

        TestNodeContext ctx = new TestNodeContext(props);
        CountDownLatch latch = new CountDownLatch(1);

        node.execute(ctx, Collections.<String, Object>emptyMap(),
                out -> latch.countDown());

        HsmsClient client = new HsmsClient("127.0.0.1", port, (short) 0);
        try {
            client.start();
            // Send S1F1 (not S6F11)
            HsmsMessage msg = new HsmsMessage((short) 0,
                    (byte) 1, (byte) 1, (byte) 0,
                    HsmsMessage.SType_DataMessage,
                    client.nextSystemBytes(), new byte[0]);
            client.sendDataMessage(msg);

            // Wait briefly — expect emit NOT called
            assertEquals(false, latch.await(500, TimeUnit.MILLISECONDS),
                    "emit fired on non-matching stream/function");
        } finally {
            try { client.close(); } catch (IOException ignore) {}
            try { ctx.getTriggers().get(0).stop(); } catch (Exception ignore) {}
        }
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }
}
