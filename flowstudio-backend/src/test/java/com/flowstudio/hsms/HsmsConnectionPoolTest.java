package com.flowstudio.hsms;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class HsmsConnectionPoolTest {

    @Autowired private HsmsConnectionPool pool;

    private final List<HsmsServer> servers = new ArrayList<>();

    @BeforeEach
    void cleanState() {
        pool.release("graph-A");
        pool.release("graph-B");
    }

    @AfterEach
    void shutdown() throws IOException {
        pool.release("graph-A");
        pool.release("graph-B");
        for (HsmsServer s : servers) {
            try { s.close(); } catch (IOException ignore) {}
        }
        servers.clear();
    }

    @Test
    void same_graph_returns_same_client() throws Exception {
        int port = startEquipmentSim();
        HsmsClient c1 = pool.connect("graph-A", "127.0.0.1", port, (short) 0);
        HsmsClient c2 = pool.connect("graph-A", "127.0.0.1", port, (short) 0);
        assertSame(c1, c2, "second connect with same params should return cached client");
        assertEquals(HsmsClient.State.SELECTED, c1.getState());
    }

    @Test
    void different_graph_gets_separate_client() throws Exception {
        int port = startEquipmentSim();
        HsmsClient cA = pool.connect("graph-A", "127.0.0.1", port, (short) 0);
        HsmsClient cB = pool.connect("graph-B", "127.0.0.1", port, (short) 0);
        assertNotSame(cA, cB);
        assertEquals(HsmsClient.State.SELECTED, cA.getState());
        assertEquals(HsmsClient.State.SELECTED, cB.getState());
    }

    @Test
    void release_closes_connection() throws Exception {
        int port = startEquipmentSim();
        HsmsClient c = pool.connect("graph-A", "127.0.0.1", port, (short) 0);
        assertTrue(pool.isConnected("graph-A"));
        pool.release("graph-A");
        assertFalse(pool.isConnected("graph-A"));
        // give receiver loop time to observe socket close
        Thread.sleep(100);
        assertEquals(HsmsClient.State.CLOSED, c.getState());
    }

    @Test
    void multiple_listeners_all_receive_incoming() throws Exception {
        int port = startEquipmentSim();
        HsmsClient client = pool.connect("graph-A", "127.0.0.1", port, (short) 0);

        AtomicInteger l1Count = new AtomicInteger();
        AtomicInteger l2Count = new AtomicInteger();
        CountDownLatch latch = new CountDownLatch(2);

        pool.addListener("graph-A", msg -> { l1Count.incrementAndGet(); latch.countDown(); });
        pool.addListener("graph-A", msg -> { l2Count.incrementAndGet(); latch.countDown(); });

        // sim connection (peer side from server's view) will echo when we send.
        // Instead, send from our client and have equipment send back via testEquipmentListener.
        // For simplicity here: bind a return path — equipment receives msg, sends S0F0.
        // We send S1F1 → equipment echoes.
        triggerEquipmentMessage(client);

        assertTrue(latch.await(2, TimeUnit.SECONDS),
                "both listeners should fire (received counts: l1=" + l1Count.get() + " l2=" + l2Count.get() + ")");
        assertEquals(1, l1Count.get());
        assertEquals(1, l2Count.get());
    }

    @Test
    void remove_listener_stops_dispatch() throws Exception {
        int port = startEquipmentSim();
        HsmsClient client = pool.connect("graph-A", "127.0.0.1", port, (short) 0);

        AtomicInteger count = new AtomicInteger();
        HsmsClient.DataMessageListener listener = msg -> count.incrementAndGet();
        pool.addListener("graph-A", listener);
        pool.removeListener("graph-A", listener);

        triggerEquipmentMessage(client);
        Thread.sleep(300);
        assertEquals(0, count.get());
    }

    /**
     * Start a sim "equipment" — passive HSMS server that echoes back whatever
     * data message arrives (incremented function). Used so the test client
     * gets an inbound data message it can observe via listeners.
     */
    private int startEquipmentSim() throws IOException {
        int port = findFreePort();
        HsmsServer[] holder = new HsmsServer[1];
        HsmsServer server = new HsmsServer(port, (short) 0, msg -> {
            // server-side received from our client; echo back
            for (HsmsClient c : findActiveClient(holder[0])) {
                try {
                    HsmsMessage echo = new HsmsMessage(msg.sessionId,
                            (byte) 0, (byte) 0, (byte) 0,
                            HsmsMessage.SType_DataMessage,
                            c.nextSystemBytes(), new byte[]{0x42});
                    c.sendDataMessage(echo);
                } catch (IOException ignore) {}
            }
        });
        holder[0] = server;
        server.start();
        servers.add(server);
        return port;
    }

    private List<HsmsClient> findActiveClient(HsmsServer server) {
        List<HsmsClient> out = new ArrayList<>();
        for (HsmsClient c : server.getConnections()) {
            if (c.getState() == HsmsClient.State.SELECTED) out.add(c);
        }
        return out;
    }

    private static void triggerEquipmentMessage(HsmsClient client) throws IOException {
        int sb = client.nextSystemBytes();
        HsmsMessage poke = new HsmsMessage((short) 0,
                (byte) 1, (byte) 1, (byte) 0,
                HsmsMessage.SType_DataMessage, sb, new byte[0]);
        client.sendDataMessage(poke);
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }
}
