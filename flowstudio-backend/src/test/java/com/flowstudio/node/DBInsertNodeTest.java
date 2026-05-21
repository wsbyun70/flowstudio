package com.flowstudio.node;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
class DBInsertNodeTest {

    @Autowired private DBInsertNode node;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void resetTable() {
        jdbc.execute("DELETE FROM production_event");
    }

    @Test
    void inserts_row_and_returns_rows_affected() {
        Map<String, Object> input = new HashMap<>();
        input.put("ceid", "CEID-1");
        input.put("rptid", "RPTID-1");

        Map<String, Object> columnMap = new LinkedHashMap<>();
        columnMap.put("ceid", "ceid");
        columnMap.put("rptid", "rptid");

        Map<String, Object> props = new HashMap<>();
        props.put("table", "production_event");
        props.put("columnMap", columnMap);

        Map<String, Object>[] captured = new Map[1];
        node.execute(new TestNodeContext(props), input, out -> captured[0] = out);

        assertNotNull(captured[0]);
        assertEquals(1, captured[0].get("rowsAffected"));

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT ceid, rptid FROM production_event");
        assertEquals(1, rows.size());
        assertEquals("CEID-1", rows.get(0).get("CEID"));
        assertEquals("RPTID-1", rows.get(0).get("RPTID"));
    }

    @Test
    void rejects_unsafe_table_name() {
        Map<String, Object> props = new HashMap<>();
        props.put("table", "production_event; DROP TABLE production_event");
        Map<String, Object> cm = new LinkedHashMap<>();
        cm.put("ceid", "ceid");
        props.put("columnMap", cm);

        assertThrows(IllegalArgumentException.class,
                () -> node.execute(new TestNodeContext(props), new HashMap<>(), out -> {}));
    }

    @Test
    void rejects_unsafe_column_name() {
        Map<String, Object> cm = new LinkedHashMap<>();
        cm.put("ceid -- comment", "ceid");

        Map<String, Object> props = new HashMap<>();
        props.put("table", "production_event");
        props.put("columnMap", cm);

        assertThrows(IllegalArgumentException.class,
                () -> node.execute(new TestNodeContext(props), new HashMap<>(), out -> {}));
    }

    @Test
    void empty_column_map_skips_silently() {
        Map<String, Object> props = new HashMap<>();
        props.put("table", "production_event");
        props.put("columnMap", new LinkedHashMap<>());

        Map<String, Object>[] captured = new Map[1];
        node.execute(new TestNodeContext(props), new HashMap<>(), out -> captured[0] = out);

        // Should not emit, no rows inserted
        assertEquals(null, captured[0]);
        Integer cnt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM production_event", Integer.class);
        assertEquals(0, cnt.intValue());
    }
}
