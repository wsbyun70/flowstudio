package com.flowstudio;

import com.flowstudio.engine.GraphDef;
import com.flowstudio.engine.GraphRunner;
import com.flowstudio.hsms.HsmsClient;
import com.flowstudio.hsms.HsmsMessage;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "flowstudio.graphs-dir=${java.io.tmpdir}/flowstudio-test-graphs-e2e")
class E2EScenarioTest {

    private static final String GRAPH_ID = "test-e2e";

    @Autowired private TestRestTemplate restRaw;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private GraphRunner runner;
    @LocalServerPort private int serverPort;

    private TestRestTemplate rest;
    private HttpServer echoServer;
    private int echoPort;
    private AtomicInteger echoHitCount;

    @BeforeEach
    void setUp() throws IOException {
        rest = restRaw.withBasicAuth("admin", "admin123");
        jdbc.execute("DELETE FROM production_event");
        echoHitCount = new AtomicInteger();
        echoServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        echoPort = echoServer.getAddress().getPort();
        echoServer.createContext("/echo", exchange -> {
            echoHitCount.incrementAndGet();
            byte[] resp = "{\"ok\":true}".getBytes();
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        echoServer.start();
    }

    @AfterEach
    void tearDown() {
        if (runner.isDeployed(GRAPH_ID)) {
            runner.undeploy(GRAPH_ID);
        }
        rest.exchange("/api/graphs/" + GRAPH_ID, HttpMethod.DELETE, null, Void.class);
        if (echoServer != null) echoServer.stop(0);
    }

    @Test
    void s6f11_propagates_through_graph_to_db_and_http() throws Exception {
        int hsmsPort = findFreePort();
        GraphDef graph = buildScenarioGraph(hsmsPort);

        // 1) PUT graph
        ResponseEntity<Map> putResp = rest.exchange(
                "/api/graphs/" + GRAPH_ID, HttpMethod.PUT,
                new HttpEntity<>(graph), Map.class);
        assertEquals(HttpStatus.OK, putResp.getStatusCode());
        assertEquals(5, putResp.getBody().get("nodes"));
        assertEquals(4, putResp.getBody().get("edges"));

        // 2) Deploy
        ResponseEntity<Map> depResp = rest.postForEntity(
                "/api/graphs/" + GRAPH_ID + "/deploy", null, Map.class);
        assertEquals(HttpStatus.OK, depResp.getStatusCode());
        assertEquals(true, depResp.getBody().get("deployed"));

        // 3) Status check
        ResponseEntity<Map> stat = rest.getForEntity(
                "/api/graphs/" + GRAPH_ID + "/status", Map.class);
        assertEquals(true, stat.getBody().get("deployed"));

        // 4) Send S6F11 via ACTIVE HSMS client
        HsmsClient client = new HsmsClient("127.0.0.1", hsmsPort, (short) 0);
        try {
            client.start();
            assertEquals(HsmsClient.State.SELECTED, client.getState());

            int sb = client.nextSystemBytes();
            HsmsMessage msg = new HsmsMessage((short) 0,
                    (byte) 6, (byte) 11, (byte) 0,
                    HsmsMessage.SType_DataMessage, sb,
                    new byte[]{0x01, 0x02, 0x03, 0x04});
            client.sendDataMessage(msg);

            // 5) Wait until DB row appears + echo hit (max 5s)
            waitUntil(() -> dbRowCount() == 1 && echoHitCount.get() == 1, 5000);

            // 6) Verify DB
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT ceid, rptid FROM production_event");
            assertEquals(1, rows.size());
            assertEquals(String.valueOf(sb), rows.get(0).get("CEID"));
            assertEquals("11", rows.get(0).get("RPTID"));

            // 7) Verify echo
            assertEquals(1, echoHitCount.get());
        } finally {
            try { client.close(); } catch (IOException ignore) {}
        }
    }

    @Test
    void deploy_unknown_graph_returns_404() {
        ResponseEntity<Map> resp = rest.postForEntity(
                "/api/graphs/does-not-exist/deploy", null, Map.class);
        assertEquals(HttpStatus.NOT_FOUND, resp.getStatusCode());
    }

    @Test
    void node_catalog_includes_all_core_nodes() {
        ResponseEntity<List> resp = rest.getForEntity("/api/nodes", List.class);
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> body = resp.getBody();
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (Map<String, Object> n : body) ids.add(String.valueOf(n.get("id")));
        assertTrue(ids.contains("util.log"));
        assertTrue(ids.contains("logic.parse-body"));
        assertTrue(ids.contains("db.insert"));
        assertTrue(ids.contains("external.http-post"));
        assertTrue(ids.contains("hsms.on-equipment-message"));
    }

    @Test
    void hot_swap_redeploys_with_new_properties() throws Exception {
        int hsmsPort1 = findFreePort();
        rest.exchange("/api/graphs/" + GRAPH_ID, HttpMethod.PUT,
                new HttpEntity<>(buildScenarioGraph(hsmsPort1)), Map.class);
        rest.postForEntity("/api/graphs/" + GRAPH_ID + "/deploy", null, Map.class);
        assertTrue(runner.isDeployed(GRAPH_ID));

        // Redeploy with different port
        int hsmsPort2 = findFreePort();
        rest.exchange("/api/graphs/" + GRAPH_ID, HttpMethod.PUT,
                new HttpEntity<>(buildScenarioGraph(hsmsPort2)), Map.class);
        rest.postForEntity("/api/graphs/" + GRAPH_ID + "/deploy", null, Map.class);
        assertTrue(runner.isDeployed(GRAPH_ID));

        // Connect to the new port — should work
        HsmsClient client = new HsmsClient("127.0.0.1", hsmsPort2, (short) 0);
        try {
            client.start();
            assertEquals(HsmsClient.State.SELECTED, client.getState());
        } finally {
            try { client.close(); } catch (IOException ignore) {}
        }
    }

    private GraphDef buildScenarioGraph(int hsmsPort) {
        GraphDef g = new GraphDef();
        g.setId(GRAPH_ID);
        g.setName("E2E Scenario");
        g.setVersion(1);

        GraphDef.NodeDef n1 = node("n1", "hsms.on-equipment-message", map(
                "port", hsmsPort, "stream", 6, "function", 11, "sessionId", 0));
        GraphDef.NodeDef n2 = node("n2", "logic.parse-body", map("paths", Arrays.asList(
                map("name", "ceid", "source", "header.systemBytes"),
                map("name", "rptid", "source", "header.function")
        )));
        GraphDef.NodeDef n3 = node("n3", "db.insert", map(
                "table", "production_event",
                "columnMap", linkedMap("ceid", "ceid", "rptid", "rptid")));
        GraphDef.NodeDef n4 = node("n4", "external.http-post", map(
                "url", "http://127.0.0.1:" + echoPort + "/echo"));
        GraphDef.NodeDef n5 = node("n5", "util.log", map(
                "level", "INFO", "template", "processed: ceid={ceid} rptid={rptid}"));
        g.setNodes(Arrays.asList(n1, n2, n3, n4, n5));

        g.setEdges(Arrays.asList(
                edge("e1", "n1", "n2"),
                edge("e2", "n2", "n3"),
                edge("e3", "n2", "n4"),
                edge("e4", "n2", "n5")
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

    private static Map<String, Object> linkedMap(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }

    private int dbRowCount() {
        Integer cnt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM production_event", Integer.class);
        return cnt == null ? 0 : cnt;
    }

    private static void waitUntil(BoolCondition cond, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (cond.test()) return;
            Thread.sleep(50);
        }
    }

    @FunctionalInterface
    private interface BoolCondition { boolean test(); }
}
