package com.flowstudio;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.flowstudio.engine.GraphDef;
import com.flowstudio.engine.GraphRunner;
import com.flowstudio.hsms.HsmsClient;
import com.flowstudio.hsms.HsmsMessage;
import com.flowstudio.hsms.HsmsServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URL;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "flowstudio.graphs-dir=${java.io.tmpdir}/flowstudio-test-graphs-c")
class ScenarioCTest {

    private static final String GRAPH_ID = "test-scenario-c";

    @Autowired private TestRestTemplate restRaw;
    @Autowired private GraphRunner runner;
    @LocalServerPort private int serverPort;

    private TestRestTemplate rest;
    private HsmsServer equipmentSim;
    private CountDownLatch equipmentReceived;
    private AtomicReference<HsmsMessage> lastEquipmentReceived;
    private ListAppender<ILoggingEvent> logAppender;
    private Logger nodeLogger;

    @BeforeEach
    void setUp() throws IOException {
        rest = restRaw.withBasicAuth("admin", "admin123");
        equipmentReceived = new CountDownLatch(1);
        lastEquipmentReceived = new AtomicReference<>();
        equipmentSim = null;
        logAppender = new ListAppender<>();
        logAppender.start();
        nodeLogger = (Logger) LoggerFactory.getLogger("graph." + GRAPH_ID + ".n3");
        nodeLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        if (runner.isDeployed(GRAPH_ID)) runner.undeploy(GRAPH_ID);
        rest.exchange("/api/graphs/" + GRAPH_ID, HttpMethod.DELETE, null, Void.class);
        if (equipmentSim != null) {
            try { equipmentSim.close(); } catch (IOException ignore) {}
        }
        if (nodeLogger != null && logAppender != null) {
            nodeLogger.detachAppender(logAppender);
            logAppender.stop();
        }
    }

    @Test
    void external_http_triggers_s2f41_and_captures_reply() throws Exception {
        int equipmentPort = startEquipmentSim(/* replyEnabled = */ true);
        int triggerPort = findFreePort();

        GraphDef graph = buildGraph(triggerPort, equipmentPort, /* wbit = */ true);

        // 1) PUT + Deploy
        rest.exchange("/api/graphs/" + GRAPH_ID, HttpMethod.PUT,
                new HttpEntity<>(graph), Map.class);
        ResponseEntity<Map> dep = rest.postForEntity(
                "/api/graphs/" + GRAPH_ID + "/deploy", null, Map.class);
        assertEquals(HttpStatus.OK, dep.getStatusCode());
        assertEquals(true, dep.getBody().get("deployed"));

        // 2) Fire the external trigger via raw HTTP (POST to our OnHttpRequest port)
        int responseCode = postJson("http://127.0.0.1:" + triggerPort + "/rcmd",
                "{\"recipeId\":\"R-001\",\"lotId\":\"LOT-A\"}");
        assertEquals(200, responseCode);

        // 3) Equipment sim should have received the S2F41
        assertTrue(equipmentReceived.await(3, TimeUnit.SECONDS),
                "equipment did not receive S2F41 within 3s");
        HsmsMessage recv = lastEquipmentReceived.get();
        assertNotNull(recv);
        assertEquals(2, recv.getStream());
        assertEquals(41, recv.getFunction());
        assertTrue(recv.isWbit(), "W bit should be set");

        // 4) LogNode (downstream of SendPrimary) should have logged replyTimeout=false
        waitForLogEntryContaining("replyTimeout=false", 3000);
    }

    @Test
    void external_http_triggers_s2f41_with_no_reply_yields_timeout() throws Exception {
        int equipmentPort = startEquipmentSim(/* replyEnabled = */ false);
        int triggerPort = findFreePort();

        GraphDef graph = buildGraph(triggerPort, equipmentPort, /* wbit = */ true);
        // tighten timeout for fast test
        graph.getNodes().get(1).getProperties().put("replyTimeoutMs", 300);

        rest.exchange("/api/graphs/" + GRAPH_ID, HttpMethod.PUT,
                new HttpEntity<>(graph), Map.class);
        rest.postForEntity("/api/graphs/" + GRAPH_ID + "/deploy", null, Map.class);

        int responseCode = postJson("http://127.0.0.1:" + triggerPort + "/rcmd",
                "{}");
        assertEquals(200, responseCode);

        assertTrue(equipmentReceived.await(3, TimeUnit.SECONDS));
        waitForLogEntryContaining("replyTimeout=true", 3000);
    }

    /* ---------- Helpers ---------- */

    /**
     * Equipment simulator: PASSIVE HSMS server.
     *   - records every incoming data message via lastEquipmentReceived + equipmentReceived
     *   - if replyEnabled, sends back a message with function+1 and same systemBytes
     */
    private int startEquipmentSim(boolean replyEnabled) throws IOException {
        int port = findFreePort();
        HsmsServer[] holder = new HsmsServer[1];
        HsmsServer server = new HsmsServer(port, (short) 0, msg -> {
            lastEquipmentReceived.set(msg);
            equipmentReceived.countDown();
            if (!replyEnabled) return;
            for (HsmsClient c : holder[0].getConnections()) {
                if (c.getState() != HsmsClient.State.SELECTED) continue;
                try {
                    HsmsMessage rsp = new HsmsMessage(msg.sessionId,
                            (byte) (msg.getStream() & 0x7F),
                            (byte) (msg.getFunction() + 1),
                            (byte) 0,
                            HsmsMessage.SType_DataMessage,
                            msg.systemBytes,
                            new byte[]{(byte) 0xAA});
                    c.sendDataMessage(rsp);
                } catch (IOException ignore) {}
            }
        });
        holder[0] = server;
        server.start();
        equipmentSim = server;
        return port;
    }

    private GraphDef buildGraph(int triggerPort, int equipmentPort, boolean wbit) {
        GraphDef g = new GraphDef();
        g.setId(GRAPH_ID);
        g.setName("Scenario C: external -> S2F41");
        g.setVersion(1);

        GraphDef.NodeDef n1 = node("n1", "external.on-http-request", map(
                "port", triggerPort, "path", "/rcmd"));
        GraphDef.NodeDef n2 = node("n2", "hsms.send-primary", map(
                "host", "127.0.0.1",
                "port", equipmentPort,
                "sessionId", 0,
                "stream", 2,
                "function", 41,
                "wbit", wbit ? "true" : "false",
                "replyTimeoutMs", 3000,
                "bodyHex", "0102"));
        GraphDef.NodeDef n3 = node("n3", "util.log", map(
                "level", "INFO",
                "template", "Scenario C result: sent={sent} replyTimeout={replyTimeout}"));
        g.setNodes(Arrays.asList(n1, n2, n3));

        g.setEdges(Arrays.asList(
                edge("e1", "n1", "n2"),
                edge("e2", "n2", "n3")
        ));
        return g;
    }

    private static GraphDef.NodeDef node(String id, String type, Map<String, Object> props) {
        GraphDef.NodeDef n = new GraphDef.NodeDef();
        n.setId(id);
        n.setType(type);
        n.setProperties(props);
        return n;
    }

    private static GraphDef.EdgeDef edge(String id, String source, String target) {
        GraphDef.EdgeDef e = new GraphDef.EdgeDef();
        e.setId(id);
        e.setSource(source);
        e.setSourcePort("out");
        e.setTarget(target);
        e.setTargetPort("in");
        return e;
    }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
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

    private void waitForLogEntryContaining(String needle, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            for (ILoggingEvent ev : logAppender.list) {
                if (ev.getFormattedMessage().contains(needle)) return;
            }
            Thread.sleep(50);
        }
        StringBuilder seen = new StringBuilder();
        for (ILoggingEvent ev : logAppender.list) {
            seen.append("  ").append(ev.getFormattedMessage()).append("\n");
        }
        throw new AssertionError(
                "Did not find log entry containing '" + needle + "' within " + timeoutMs + "ms.\n"
                        + "Captured log entries:\n" + (seen.length() == 0 ? "  (none)" : seen.toString()));
    }
}
