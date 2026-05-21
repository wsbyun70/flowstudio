package com.flowstudio.rest;

import com.flowstudio.engine.NodeRegistry;
import com.flowstudio.node.FlowNode;
import com.flowstudio.node.NodeSchema;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/**
 * GET /api/nodes — returns metadata for every registered FlowNode so the UI
 * palette can render available nodes and their property forms.
 */
@RestController
@RequestMapping("/api/nodes")
public class NodeCatalogController {

    private final NodeRegistry registry;

    public NodeCatalogController(NodeRegistry registry) {
        this.registry = registry;
    }

    @GetMapping
    public List<NodeInfo> list() {
        List<NodeInfo> result = new ArrayList<>();
        for (FlowNode n : registry.all()) {
            result.add(new NodeInfo(n.getId(), n.getDisplayName(), n.getSchema()));
        }
        return result;
    }

    public static final class NodeInfo {
        private final String id;
        private final String displayName;
        private final NodeSchema schema;

        public NodeInfo(String id, String displayName, NodeSchema schema) {
            this.id = id;
            this.displayName = displayName;
            this.schema = schema;
        }

        public String getId() { return id; }
        public String getDisplayName() { return displayName; }
        public NodeSchema getSchema() { return schema; }
    }
}
