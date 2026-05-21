package com.flowstudio.node;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * INSERTs one row into the configured table.
 *
 * properties.table     = "production_event"
 * properties.columnMap = {ceid: "ceid", rptid: "rptid"}  // column → input key
 *
 * Output: {rowsAffected: 1}
 *
 * Identifier safety: table and column names are validated against [A-Za-z_][A-Za-z0-9_]*
 * since they are interpolated into the SQL. Values use parameter binding.
 */
@Component
public class DBInsertNode implements FlowNode {

    private static final Pattern SAFE_IDENT = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private final JdbcTemplate jdbc;

    @Autowired
    public DBInsertNode(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override public String getId() { return "db.insert"; }

    @Override public String getDisplayName() { return "DB Insert"; }

    @Override
    public NodeSchema getSchema() {
        return new NodeSchema(
                "DB",
                Arrays.asList(new NodeSchema.PortSpec("in", "object")),
                Arrays.asList(new NodeSchema.PortSpec("out", "object")),
                Arrays.asList(
                        new NodeSchema.PropertySpec("table", "Table", "string", "", true),
                        new NodeSchema.PropertySpec("columnMap", "Column Map", "object", "{}", true)
                )
        );
    }

    @Override
    public void execute(NodeContext ctx,
                        Map<String, Object> input,
                        Consumer<Map<String, Object>> emit) {
        Map<String, Object> props = ctx.getProperties();
        String table = String.valueOf(props.get("table"));
        Object cmObj = props.get("columnMap");

        checkIdent(table, "table");
        if (!(cmObj instanceof Map) || ((Map<?, ?>) cmObj).isEmpty()) {
            ctx.log(LogLevel.WARN, "DBInsert skipped — empty columnMap");
            return;
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> cm = (Map<String, Object>) cmObj;

        List<String> cols = new ArrayList<>(cm.keySet());
        List<Object> values = new ArrayList<>(cols.size());
        StringBuilder sql = new StringBuilder("INSERT INTO ").append(table).append(" (");
        for (int i = 0; i < cols.size(); i++) {
            String col = cols.get(i);
            checkIdent(col, "column");
            if (i > 0) sql.append(',');
            sql.append(col);

            String inputKey = String.valueOf(cm.get(col));
            values.add(input == null ? null : input.get(inputKey));
        }
        sql.append(") VALUES (");
        for (int i = 0; i < cols.size(); i++) {
            if (i > 0) sql.append(',');
            sql.append('?');
        }
        sql.append(')');

        int rows = jdbc.update(sql.toString(), values.toArray());

        Map<String, Object> out = new HashMap<>();
        out.put("rowsAffected", rows);
        emit.accept(out);
    }

    private static void checkIdent(String s, String kind) {
        if (s == null || !SAFE_IDENT.matcher(s).matches()) {
            throw new IllegalArgumentException("Unsafe " + kind + " identifier: " + s);
        }
    }
}
