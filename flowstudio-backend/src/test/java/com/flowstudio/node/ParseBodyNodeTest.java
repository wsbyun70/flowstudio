package com.flowstudio.node;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class ParseBodyNodeTest {

    @Autowired private ParseBodyNode node;

    @Test
    void schema_has_expected_metadata() {
        NodeSchema s = node.getSchema();
        assertEquals("Logic", s.getCategory());
        assertEquals(1, s.getOutputs().size());
        assertEquals("paths", s.getProperties().get(0).getName());
    }

    @Test
    void extracts_top_level_field() {
        Map<String, Object> input = new HashMap<>();
        input.put("ceid", 1234);
        input.put("rptid", 5678);

        Map<String, Object> output = run(input, Arrays.asList(
                pathEntry("CEID", "ceid"),
                pathEntry("RPTID", "rptid")
        ));

        assertEquals(1234, output.get("CEID"));
        assertEquals(5678, output.get("RPTID"));
    }

    @Test
    void extracts_nested_field_with_dot_notation() {
        Map<String, Object> header = new HashMap<>();
        header.put("stream", 6);
        header.put("function", 11);
        Map<String, Object> input = new HashMap<>();
        input.put("header", header);

        Map<String, Object> output = run(input, Arrays.asList(
                pathEntry("s", "header.stream"),
                pathEntry("f", "header.function")
        ));

        assertEquals(6, output.get("s"));
        assertEquals(11, output.get("f"));
    }

    @Test
    void missing_path_yields_null() {
        Map<String, Object> input = new HashMap<>();
        input.put("a", 1);

        Map<String, Object> output = run(input, Arrays.asList(
                pathEntry("x", "missing"),
                pathEntry("y", "a.deeper.missing")
        ));

        assertTrue(output.containsKey("x"));
        assertNull(output.get("x"));
        assertNull(output.get("y"));
    }

    @Test
    void empty_paths_yields_empty_output() {
        Map<String, Object> output = run(new HashMap<>(), Collections.emptyList());
        assertNotNull(output);
        assertTrue(output.isEmpty());
    }

    @Test
    void lookup_path_handles_null_input() {
        assertNull(ParseBodyNode.lookupPath(null, "any"));
    }

    private Map<String, Object> run(Map<String, Object> input, List<Map<String, Object>> paths) {
        Map<String, Object> props = new HashMap<>();
        props.put("paths", paths);
        TestNodeContext ctx = new TestNodeContext(props);
        Map<String, Object>[] captured = new Map[1];
        node.execute(ctx, input, out -> captured[0] = out);
        return captured[0];
    }

    private static Map<String, Object> pathEntry(String name, String source) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("source", source);
        return m;
    }
}
