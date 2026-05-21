package com.flowstudio.engine;

import com.flowstudio.node.FlowNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Collects every FlowNode bean and indexes by id. Fails fast on duplicate ids.
 */
@Component
public class NodeRegistry {

    private final Map<String, FlowNode> byId = new LinkedHashMap<>();

    @Autowired
    public NodeRegistry(List<FlowNode> nodes) {
        for (FlowNode n : nodes) {
            String id = n.getId();
            if (id == null || id.isEmpty()) {
                throw new IllegalStateException(
                        "FlowNode without id: " + n.getClass().getName());
            }
            FlowNode prev = byId.put(id, n);
            if (prev != null) {
                throw new IllegalStateException(
                        "Duplicate FlowNode id '" + id + "': "
                                + prev.getClass().getName() + " vs " + n.getClass().getName());
            }
        }
    }

    public FlowNode get(String id) {
        FlowNode n = byId.get(id);
        if (n == null) {
            throw new IllegalArgumentException("Unknown node type: " + id);
        }
        return n;
    }

    public boolean contains(String id) {
        return byId.containsKey(id);
    }

    public Collection<FlowNode> all() {
        return Collections.unmodifiableCollection(byId.values());
    }
}
