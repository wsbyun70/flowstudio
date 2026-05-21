package com.flowstudio.node;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * In-memory NodeContext for unit tests — captures registered triggers and log entries.
 */
public final class TestNodeContext implements NodeContext {

    private final String graphId;
    private final String nodeId;
    private final Map<String, Object> properties;
    private final List<Trigger> triggers = new ArrayList<>();
    private final List<String> logEntries = new ArrayList<>();
    private boolean cancelled;

    public TestNodeContext(Map<String, Object> properties) {
        this("test-graph", "test-node", properties);
    }

    public TestNodeContext(String graphId, String nodeId, Map<String, Object> properties) {
        this.graphId = graphId;
        this.nodeId = nodeId;
        this.properties = properties == null ? Collections.<String, Object>emptyMap() : properties;
    }

    @Override public String getGraphId() { return graphId; }
    @Override public String getNodeId() { return nodeId; }
    @Override public Map<String, Object> getProperties() { return properties; }
    @Override public boolean isCancelled() { return cancelled; }

    @Override
    public void log(LogLevel level, String message) {
        logEntries.add(level + ": " + message);
    }

    @Override
    public void registerTrigger(Trigger trigger) {
        triggers.add(trigger);
    }

    public List<Trigger> getTriggers() { return triggers; }
    public List<String> getLogEntries() { return logEntries; }
    public void setCancelled(boolean cancelled) { this.cancelled = cancelled; }
}
