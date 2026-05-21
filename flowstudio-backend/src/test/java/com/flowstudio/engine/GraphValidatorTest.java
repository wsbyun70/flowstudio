package com.flowstudio.engine;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class GraphValidatorTest {

    @Autowired private GraphValidator validator;

    @Test
    void valid_simple_log_graph_passes() {
        GraphDef g = new GraphDef();
        g.setId("g");
        g.setVersion(1);
        g.setNodes(Collections.singletonList(node("n1", "util.log", map("level", "INFO", "template", "hi"))));
        g.setEdges(Collections.<GraphDef.EdgeDef>emptyList());

        ValidationResult r = validator.validate(g);
        assertTrue(r.isValid(), "expected valid, got: " + summary(r));
    }

    @Test
    void empty_graph_is_warning_not_error() {
        GraphDef g = new GraphDef();
        g.setId("g");
        g.setNodes(Collections.<GraphDef.NodeDef>emptyList());

        ValidationResult r = validator.validate(g);
        assertTrue(r.isValid());
        assertEquals(1, r.getWarningCount());
        assertEquals(ValidationIssue.Code.GRAPH_EMPTY, r.getIssues().get(0).getCode());
    }

    @Test
    void duplicate_node_id_is_error() {
        GraphDef g = new GraphDef();
        g.setId("g");
        g.setNodes(Arrays.asList(
                node("n1", "util.log", map("level", "INFO", "template", "a")),
                node("n1", "util.log", map("level", "INFO", "template", "b"))
        ));
        g.setEdges(Collections.<GraphDef.EdgeDef>emptyList());

        ValidationResult r = validator.validate(g);
        assertFalse(r.isValid());
        assertCodes(r, ValidationIssue.Code.DUPLICATE_NODE_ID);
    }

    @Test
    void unknown_node_type_is_error() {
        GraphDef g = new GraphDef();
        g.setId("g");
        g.setNodes(Collections.singletonList(
                node("n1", "does.not.exist", new HashMap<>())));
        g.setEdges(Collections.<GraphDef.EdgeDef>emptyList());

        ValidationResult r = validator.validate(g);
        assertFalse(r.isValid());
        assertCodes(r, ValidationIssue.Code.UNKNOWN_NODE_TYPE);
    }

    @Test
    void dangling_edge_is_error() {
        GraphDef g = new GraphDef();
        g.setId("g");
        g.setNodes(Collections.singletonList(node("n1", "util.log", map("level", "INFO"))));
        g.setEdges(Collections.singletonList(edge("e1", "n1", "ghost")));

        ValidationResult r = validator.validate(g);
        assertFalse(r.isValid());
        boolean found = false;
        for (ValidationIssue i : r.getIssues()) {
            if (i.getCode() == ValidationIssue.Code.DANGLING_EDGE && "e1".equals(i.getEdgeId())) {
                found = true; break;
            }
        }
        assertTrue(found, "expected dangling edge issue on edge e1");
    }

    @Test
    void cycle_is_error() {
        // n1 -> n2 -> n1
        GraphDef g = new GraphDef();
        g.setId("g");
        g.setNodes(Arrays.asList(
                node("n1", "util.log", map()),
                node("n2", "util.log", map())
        ));
        g.setEdges(Arrays.asList(
                edge("e1", "n1", "n2"),
                edge("e2", "n2", "n1")
        ));

        ValidationResult r = validator.validate(g);
        assertFalse(r.isValid());
        assertCodes(r, ValidationIssue.Code.CYCLE_DETECTED);
    }

    @Test
    void unconnected_input_is_warning_for_non_trigger_node() {
        // ParseBody (non-trigger) with no incoming edge → WARNING
        GraphDef g = new GraphDef();
        g.setId("g");
        g.setNodes(Collections.singletonList(
                node("n1", "logic.parse-body", map("paths", new ArrayList<>()))));
        g.setEdges(Collections.<GraphDef.EdgeDef>emptyList());

        ValidationResult r = validator.validate(g);
        assertTrue(r.isValid()); // warnings don't fail
        boolean found = false;
        for (ValidationIssue i : r.getIssues()) {
            if (i.getCode() == ValidationIssue.Code.UNCONNECTED_INPUT) {
                found = true; break;
            }
        }
        assertTrue(found, "expected UNCONNECTED_INPUT warning");
    }

    @Test
    void trigger_node_without_input_is_not_warned() {
        // OnHttpRequest is a Trigger — no input, but no warning
        GraphDef g = new GraphDef();
        g.setId("g");
        g.setNodes(Collections.singletonList(
                node("n1", "external.on-http-request", map("port", 9001, "path", "/x"))));
        g.setEdges(Collections.<GraphDef.EdgeDef>emptyList());

        ValidationResult r = validator.validate(g);
        for (ValidationIssue i : r.getIssues()) {
            assertFalse(i.getCode() == ValidationIssue.Code.UNCONNECTED_INPUT,
                    "Trigger should not produce UNCONNECTED_INPUT");
        }
    }

    @Test
    void unconnected_output_warning() {
        GraphDef g = new GraphDef();
        g.setId("g");
        g.setNodes(Collections.singletonList(
                node("n1", "external.on-http-request", map("port", 9001, "path", "/x"))));
        g.setEdges(Collections.<GraphDef.EdgeDef>emptyList());

        ValidationResult r = validator.validate(g);
        boolean found = false;
        for (ValidationIssue i : r.getIssues()) {
            if (i.getCode() == ValidationIssue.Code.UNCONNECTED_OUTPUT) {
                found = true; break;
            }
        }
        assertTrue(found, "expected UNCONNECTED_OUTPUT warning");
    }

    /* ---------- helpers ---------- */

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
        e.setTarget(target);
        e.setSourcePort("out");
        e.setTargetPort("in");
        return e;
    }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }

    private static void assertCodes(ValidationResult r, ValidationIssue.Code expected) {
        boolean found = false;
        for (ValidationIssue i : r.getIssues()) {
            if (i.getCode() == expected) { found = true; break; }
        }
        assertTrue(found, "expected code " + expected + " not present in: " + summary(r));
    }

    private static String summary(ValidationResult r) {
        StringBuilder sb = new StringBuilder();
        for (ValidationIssue i : r.getIssues()) {
            sb.append(i.getLevel()).append('/').append(i.getCode())
                    .append('@').append(i.getNodeId() != null ? i.getNodeId() : i.getEdgeId())
                    .append(": ").append(i.getMessage()).append("; ");
        }
        return sb.toString();
    }
}
