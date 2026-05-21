package com.flowstudio.node;

import com.flowstudio.hsms.HsmsClient;
import com.flowstudio.hsms.HsmsConnectionPool;
import com.flowstudio.hsms.HsmsMessage;
import com.flowstudio.hsms.HsmsServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class SendPrimaryNodeTest {

    @Autowired private SendPrimaryNode node;
    @Autowired private HsmsConnectionPool pool;

    private final List<HsmsServer> servers = new ArrayList<>();

    @AfterEach
    void cleanup() throws IOException {
        pool.release("test-graph");
        for (HsmsServer s : servers) {
            try { s.close(); } catch (IOException ignore) {}
        }
        servers.clear();
    }

    @Test
    void schema_metadata() {
        NodeSchema s = node.getSchema();
        assertEquals("HSMS", s.getCategory());
        assertEquals(8, s.getProperties().size());
    }

    @Test
    void sends_message_without_reply_when_wbit_false() throws Exception {
        AtomicReference<HsmsMessage> serverReceived = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);

        int port = findFreePort();
        HsmsServer server = new HsmsServer(port, (short) 0, msg -> {
            serverReceived.set(msg);
            latch.countDown();
        });
        server.start();
        servers.add(server);

        Map<String, Object> props = new HashMap<>();
        props.put("host", "127.0.0.1");
        props.put("port", port);
        props.put("stream", 2);
        props.put("function", 41);
        props.put("wbit", "false");
        props.put("bodyHex", "0102FF");

        TestNodeContext ctx = new TestNodeContext("test-graph", "n1", props);
        Map<String, Object>[] captured = new Map[1];
        node.execute(ctx, new HashMap<>(), out -> captured[0] = out);

        assertTrue(latch.await(2, TimeUnit.SECONDS), "equipment did not receive message");

        HsmsMessage recv = serverReceived.get();
        assertEquals(2, recv.getStream());
        assertEquals(41, recv.getFunction());
        assertFalse(recv.isWbit(), "wbit should be off");
        assertArrayEquals(new byte[]{0x01, 0x02, (byte) 0xFF}, recv.data);

        assertNotNull(captured[0]);
        assertEquals(Boolean.TRUE, captured[0].get("sent"));
        assertNull(captured[0].get("reply"));
        assertEquals(Boolean.FALSE, captured[0].get("replyTimeout"));
    }

    @Test
    void sends_and_waits_for_reply_when_wbit_true() throws Exception {
        int port = findFreePort();
        // Equipment sim: when it receives a data message, reply with same systemBytes
        HsmsServer[] serverHolder = new HsmsServer[1];
        HsmsServer server = new HsmsServer(port, (short) 0, msg -> {
            for (HsmsClient c : serverHolder[0].getConnections()) {
                if (c.getState() != HsmsClient.State.SELECTED) continue;
                try {
                    HsmsMessage rsp = new HsmsMessage(msg.sessionId,
                            (byte) (msg.getStream() & 0x7F),
                            (byte) (msg.getFunction() + 1),  // F+1 = reply
                            (byte) 0,
                            HsmsMessage.SType_DataMessage,
                            msg.systemBytes,                  // same systemBytes
                            new byte[]{(byte) 0xAA, (byte) 0xBB});
                    c.sendDataMessage(rsp);
                } catch (IOException ignore) {}
            }
        });
        serverHolder[0] = server;
        server.start();
        servers.add(server);

        Map<String, Object> props = new HashMap<>();
        props.put("host", "127.0.0.1");
        props.put("port", port);
        props.put("stream", 2);
        props.put("function", 41);
        props.put("wbit", "true");
        props.put("replyTimeoutMs", 3000);
        props.put("bodyHex", "01");

        TestNodeContext ctx = new TestNodeContext("test-graph", "n1", props);
        Map<String, Object>[] captured = new Map[1];
        node.execute(ctx, new HashMap<>(), out -> captured[0] = out);

        assertNotNull(captured[0]);
        assertEquals(Boolean.TRUE, captured[0].get("sent"));
        assertEquals(Boolean.FALSE, captured[0].get("replyTimeout"));

        @SuppressWarnings("unchecked")
        Map<String, Object> reply = (Map<String, Object>) captured[0].get("reply");
        assertNotNull(reply, "reply should be captured");
        assertEquals(2, reply.get("stream"));
        assertEquals(42, reply.get("function"));
        assertArrayEquals(new byte[]{(byte) 0xAA, (byte) 0xBB}, (byte[]) reply.get("body"));
    }

    @Test
    void reply_timeout_marked_when_no_response() throws Exception {
        int port = findFreePort();
        // Equipment sim that swallows the message — no reply
        HsmsServer server = new HsmsServer(port, (short) 0, msg -> { /* no reply */ });
        server.start();
        servers.add(server);

        Map<String, Object> props = new HashMap<>();
        props.put("host", "127.0.0.1");
        props.put("port", port);
        props.put("stream", 2);
        props.put("function", 41);
        props.put("wbit", "true");
        props.put("replyTimeoutMs", 300);

        TestNodeContext ctx = new TestNodeContext("test-graph", "n1", props);
        Map<String, Object>[] captured = new Map[1];
        node.execute(ctx, new HashMap<>(), out -> captured[0] = out);

        assertEquals(Boolean.TRUE, captured[0].get("replyTimeout"));
        assertNull(captured[0].get("reply"));
    }

    @Test
    void uses_input_body_when_present() throws Exception {
        AtomicReference<HsmsMessage> serverReceived = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);

        int port = findFreePort();
        HsmsServer server = new HsmsServer(port, (short) 0, msg -> {
            serverReceived.set(msg);
            latch.countDown();
        });
        server.start();
        servers.add(server);

        Map<String, Object> props = new HashMap<>();
        props.put("host", "127.0.0.1");
        props.put("port", port);
        props.put("wbit", "false");
        props.put("bodyHex", "DEAD");

        Map<String, Object> input = new HashMap<>();
        input.put("body", new byte[]{0x77, (byte) 0x88});

        TestNodeContext ctx = new TestNodeContext("test-graph", "n1", props);
        node.execute(ctx, input, out -> {});

        assertTrue(latch.await(2, TimeUnit.SECONDS));
        assertArrayEquals(new byte[]{0x77, (byte) 0x88}, serverReceived.get().data,
                "input.body should override properties.bodyHex");
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }
}
