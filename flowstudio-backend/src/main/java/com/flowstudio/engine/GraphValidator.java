package com.flowstudio.engine;

import com.flowstudio.node.FlowNode;
import com.flowstudio.node.NodeSchema;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Static analysis of a GraphDef before save/deploy.
 *
 * Rules:
 *  - DUPLICATE_NODE_ID         — same node id appears more than once
 *  - UNKNOWN_NODE_TYPE         — node references a type not in NodeRegistry
 *  - MISSING_REQUIRED_PROPERTY — a property marked required on the schema is absent or blank
 *  - DANGLING_EDGE             — edge source/target points to a missing node id
 *  - CYCLE_DETECTED            — graph has a cycle (recursive interpreter would loop)
 *  - UNCONNECTED_INPUT         — non-trigger node has no incoming edge (warning)
 *  - UNCONNECTED_OUTPUT        — node has output port(s) but no outgoing edge (warning)
 *
 * Errors block save and deploy; warnings only inform.
 */
@Component
public class GraphValidator {

    private final NodeRegistry registry;

    public GraphValidator(NodeRegistry registry) {
        this.registry = registry;
    }

    public ValidationResult validate(GraphDef graph) {
        List<ValidationIssue> issues = new ArrayList<>();

        if (graph == null || graph.getNodes() == null || graph.getNodes().isEmpty()) {
            issues.add(ValidationIssue.warning(
                    ValidationIssue.Code.GRAPH_EMPTY, null,
                    "Graph has no nodes."));
            return new ValidationResult(issues);
        }

        Map<String, GraphDef.NodeDef> byId = new HashMap<>();
        Set<String> duplicates = new HashSet<>();
        for (GraphDef.NodeDef n : graph.getNodes()) {
            if (byId.containsKey(n.getId())) {
                duplicates.add(n.getId());
            } else {
                byId.put(n.getId(), n);
            }
        }
        for (String dupId : duplicates) {
            issues.add(ValidationIssue.error(
                    ValidationIssue.Code.DUPLICATE_NODE_ID, dupId,
                    "Duplicate node id: " + dupId));
        }

        // Schema lookups + required property check
        Map<String, FlowNode> implByNodeId = new HashMap<>();
        for (GraphDef.NodeDef n : graph.getNodes()) {
            if (n.getType() == null || !registry.contains(n.getType())) {
                issues.add(ValidationIssue.error(
                        ValidationIssue.Code.UNKNOWN_NODE_TYPE, n.getId(),
                        "Unknown node type: " + n.getType()));
                continue;
            }
            FlowNode impl = registry.get(n.getType());
            implByNodeId.put(n.getId(), impl);

            NodeSchema schema = impl.getSchema();
            Map<String, Object> props = n.getProperties();
            for (NodeSchema.PropertySpec spec : schema.getProperties()) {
                if (!spec.isRequired()) continue;
                Object v = props == null ? null : props.get(spec.getName());
                if (isBlank(v)) {
                    issues.add(ValidationIssue.error(
                            ValidationIssue.Code.MISSING_REQUIRED_PROPERTY, n.getId(),
                            "Required property '" + spec.getName() + "' is empty"));
                }
            }
        }

        // Edge validation
        Set<String> hasInbound = new HashSet<>();
        Set<String> hasOutbound = new HashSet<>();
        Map<String, List<String>> adj = new HashMap<>();
        for (GraphDef.EdgeDef e : graph.getEdges()) {
            String src = e.getSource();
            String tgt = e.getTarget();
            if (src == null || !byId.containsKey(src)) {
                issues.add(ValidationIssue.errorEdge(
                        ValidationIssue.Code.DANGLING_EDGE, e.getId(),
                        "Edge source not found: " + src));
                continue;
            }
            if (tgt == null || !byId.containsKey(tgt)) {
                issues.add(ValidationIssue.errorEdge(
                        ValidationIssue.Code.DANGLING_EDGE, e.getId(),
                        "Edge target not found: " + tgt));
                continue;
            }
            hasInbound.add(tgt);
            hasOutbound.add(src);
            adj.computeIfAbsent(src, k -> new ArrayList<>()).add(tgt);
        }

        // Cycle detection (DFS with 3-color marking)
        Map<String, Integer> color = new HashMap<>();
        for (String start : byId.keySet()) {
            if (color.get(start) == null) {
                if (hasCycle(start, adj, color)) {
                    issues.add(ValidationIssue.error(
                            ValidationIssue.Code.CYCLE_DETECTED, start,
                            "Cycle detected in graph (would cause infinite recursion)"));
                    break;
                }
            }
        }

        // Unconnected input / output (warnings only)
        for (GraphDef.NodeDef n : graph.getNodes()) {
            FlowNode impl = implByNodeId.get(n.getId());
            if (impl == null) continue;
            NodeSchema schema = impl.getSchema();

            boolean isTrigger = "Trigger".equalsIgnoreCase(schema.getCategory())
                    || schema.getInputs().isEmpty();
            if (!isTrigger && !hasInbound.contains(n.getId())) {
                issues.add(ValidationIssue.warning(
                        ValidationIssue.Code.UNCONNECTED_INPUT, n.getId(),
                        "Node has no incoming edge"));
            }
            if (!schema.getOutputs().isEmpty() && !hasOutbound.contains(n.getId())) {
                issues.add(ValidationIssue.warning(
                        ValidationIssue.Code.UNCONNECTED_OUTPUT, n.getId(),
                        "Node output is not connected to anything"));
            }
        }

        return new ValidationResult(issues);
    }

    private static boolean isBlank(Object v) {
        if (v == null) return true;
        if (v instanceof String) {
            String s = (String) v;
            return s.isEmpty() || "null".equals(s);
        }
        if (v instanceof Map) return ((Map<?, ?>) v).isEmpty();
        if (v instanceof java.util.Collection) return ((java.util.Collection<?>) v).isEmpty();
        return false;
    }

    /** 0 = unvisited, 1 = on stack, 2 = done. Back edge from 1 → cycle. */
    private static boolean hasCycle(String node, Map<String, List<String>> adj, Map<String, Integer> color) {
        color.put(node, 1);
        List<String> next = adj.get(node);
        if (next != null) {
            for (String t : next) {
                Integer c = color.get(t);
                if (c == null) {
                    if (hasCycle(t, adj, color)) return true;
                } else if (c == 1) {
                    return true;
                }
            }
        }
        color.put(node, 2);
        return false;
    }
}
