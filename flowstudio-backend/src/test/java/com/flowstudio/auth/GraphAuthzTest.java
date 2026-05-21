package com.flowstudio.auth;

import com.flowstudio.engine.GraphDef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that ADMIN bypasses ownership and USER is restricted to graphs they own.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "flowstudio.graphs-dir=${java.io.tmpdir}/flowstudio-test-graphs-authz")
class GraphAuthzTest {

    @Autowired private TestRestTemplate rest;

    @AfterEach
    void cleanup() {
        // best-effort delete created graphs
        for (String id : Arrays.asList("admin-owned", "user-owned")) {
            rest.withBasicAuth("admin", "admin123")
                    .exchange("/api/graphs/" + id, HttpMethod.DELETE, null, Void.class);
        }
    }

    @Test
    void user_cannot_load_graph_owned_by_another_user() {
        // Admin saves graph
        saveGraph("admin", "admin123", "admin-owned");
        // User tries to load it → 403
        ResponseEntity<String> resp = rest.withBasicAuth("user", "user123")
                .getForEntity("/api/graphs/admin-owned", String.class);
        assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode());
    }

    @Test
    void admin_can_load_user_owned_graph() {
        saveGraph("user", "user123", "user-owned");
        ResponseEntity<GraphDef> resp = rest.withBasicAuth("admin", "admin123")
                .getForEntity("/api/graphs/user-owned", GraphDef.class);
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        assertEquals("user", resp.getBody().getOwner());
    }

    @Test
    void put_sets_owner_to_current_user_regardless_of_request_body() {
        GraphDef g = new GraphDef();
        g.setId("user-owned");
        g.setVersion(1);
        g.setOwner("someone-else");
        g.setNodes(Collections.singletonList(logNode()));
        g.setEdges(Collections.<GraphDef.EdgeDef>emptyList());

        rest.withBasicAuth("user", "user123")
                .exchange("/api/graphs/user-owned", HttpMethod.PUT,
                        new HttpEntity<>(g), Map.class);

        ResponseEntity<GraphDef> loaded = rest.withBasicAuth("user", "user123")
                .getForEntity("/api/graphs/user-owned", GraphDef.class);
        assertEquals("user", loaded.getBody().getOwner(),
                "owner should be overwritten to current user");
    }

    @Test
    void list_filters_to_owned_for_user_and_all_for_admin() {
        saveGraph("admin", "admin123", "admin-owned");
        saveGraph("user", "user123", "user-owned");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> adminList = rest.withBasicAuth("admin", "admin123")
                .getForObject("/api/graphs", List.class);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> userList = rest.withBasicAuth("user", "user123")
                .getForObject("/api/graphs", List.class);

        boolean adminSeesUser = adminList.stream().anyMatch(m -> "user-owned".equals(m.get("id")));
        boolean adminSeesAdmin = adminList.stream().anyMatch(m -> "admin-owned".equals(m.get("id")));
        boolean userSeesUser = userList.stream().anyMatch(m -> "user-owned".equals(m.get("id")));
        boolean userSeesAdmin = userList.stream().anyMatch(m -> "admin-owned".equals(m.get("id")));

        assertTrue(adminSeesAdmin && adminSeesUser, "admin should see all");
        assertTrue(userSeesUser, "user should see their own");
        assertEquals(false, userSeesAdmin, "user should NOT see admin's");
    }

    @Test
    void user_cannot_delete_admin_graph() {
        saveGraph("admin", "admin123", "admin-owned");
        ResponseEntity<Void> resp = rest.withBasicAuth("user", "user123")
                .exchange("/api/graphs/admin-owned", HttpMethod.DELETE, null, Void.class);
        assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode());
    }

    private void saveGraph(String username, String password, String graphId) {
        GraphDef g = new GraphDef();
        g.setId(graphId);
        g.setVersion(1);
        g.setNodes(Collections.singletonList(logNode()));
        g.setEdges(Collections.<GraphDef.EdgeDef>emptyList());

        ResponseEntity<Map> resp = rest.withBasicAuth(username, password)
                .exchange("/api/graphs/" + graphId, HttpMethod.PUT,
                        new HttpEntity<>(g), Map.class);
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        assertNotNull(resp.getBody());
        assertEquals(username, resp.getBody().get("owner"));
    }

    private static GraphDef.NodeDef logNode() {
        GraphDef.NodeDef n = new GraphDef.NodeDef();
        n.setId("n1");
        n.setType("util.log");
        Map<String, Object> props = new HashMap<>();
        props.put("level", "INFO");
        props.put("template", "test");
        n.setProperties(props);
        return n;
    }
}
