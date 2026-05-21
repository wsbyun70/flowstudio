package com.flowstudio.node;

import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Extracts named fields from upstream input by dotted path.
 *
 * properties.paths = [{name: "ceid", source: "header.stream"}, ...]
 * → output = {ceid: <value at input.header.stream>, ...}
 */
@Component
public class ParseBodyNode implements FlowNode {

    @Override public String getId() { return "logic.parse-body"; }

    @Override public String getDisplayName() { return "Parse Body"; }

    @Override
    public NodeSchema getSchema() {
        return new NodeSchema(
                "Logic",
                Arrays.asList(new NodeSchema.PortSpec("in", "any")),
                Arrays.asList(new NodeSchema.PortSpec("out", "object")),
                Arrays.asList(
                        new NodeSchema.PropertySpec("paths", "Paths", "object", "[]")
                )
        );
    }

    @Override
    public void execute(NodeContext ctx,
                        Map<String, Object> input,
                        Consumer<Map<String, Object>> emit) {
        Object pathsProp = ctx.getProperties().get("paths");
        List<?> paths = pathsProp instanceof List ? (List<?>) pathsProp : Collections.emptyList();

        Map<String, Object> out = new LinkedHashMap<>();
        for (Object p : paths) {
            if (!(p instanceof Map)) continue;
            Map<?, ?> entry = (Map<?, ?>) p;
            Object name = entry.get("name");
            Object source = entry.get("source");
            if (name == null) continue;
            out.put(String.valueOf(name),
                    lookupPath(input, source == null ? null : String.valueOf(source)));
        }
        emit.accept(out);
    }

    static Object lookupPath(Map<String, Object> input, String path) {
        if (path == null || path.isEmpty() || input == null) return null;
        Object cur = input;
        for (String part : path.split("\\.")) {
            if (cur instanceof Map) {
                cur = ((Map<?, ?>) cur).get(part);
            } else {
                return null;
            }
            if (cur == null) return null;
        }
        return cur;
    }
}
