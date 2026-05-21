package com.flowstudio.engine;

import java.util.Map;

/**
 * Spring ApplicationEvent published by GraphRunner before/after each node execute.
 * Consumed by ExecutionWebSocketHandler to push live progress to the UI.
 */
public class NodeExecutionEvent {

    public enum Status { STARTED, COMPLETED, FAILED }

    private final String graphId;
    private final String nodeId;
    private final String nodeType;
    private final Status status;
    private final Map<String, Object> input;
    private final Map<String, Object> output;
    private final String errorMessage;
    private final long timestamp;

    public NodeExecutionEvent(String graphId, String nodeId, String nodeType,
                              Status status,
                              Map<String, Object> input,
                              Map<String, Object> output,
                              String errorMessage) {
        this.graphId = graphId;
        this.nodeId = nodeId;
        this.nodeType = nodeType;
        this.status = status;
        this.input = input;
        this.output = output;
        this.errorMessage = errorMessage;
        this.timestamp = System.currentTimeMillis();
    }

    public String getGraphId() { return graphId; }
    public String getNodeId() { return nodeId; }
    public String getNodeType() { return nodeType; }
    public Status getStatus() { return status; }
    public Map<String, Object> getInput() { return input; }
    public Map<String, Object> getOutput() { return output; }
    public String getErrorMessage() { return errorMessage; }
    public long getTimestamp() { return timestamp; }
}
