package com.flowstudio.engine;

/**
 * One issue raised by GraphValidator. Errors block save/deploy; warnings only inform.
 */
public class ValidationIssue {

    public enum Level { ERROR, WARNING }

    public enum Code {
        DUPLICATE_NODE_ID,
        UNKNOWN_NODE_TYPE,
        MISSING_REQUIRED_PROPERTY,
        DANGLING_EDGE,
        CYCLE_DETECTED,
        UNCONNECTED_INPUT,
        UNCONNECTED_OUTPUT,
        GRAPH_EMPTY
    }

    private final Level level;
    private final Code code;
    private final String nodeId;
    private final String edgeId;
    private final String message;

    public ValidationIssue(Level level, Code code, String nodeId, String edgeId, String message) {
        this.level = level;
        this.code = code;
        this.nodeId = nodeId;
        this.edgeId = edgeId;
        this.message = message;
    }

    public static ValidationIssue error(Code code, String nodeId, String message) {
        return new ValidationIssue(Level.ERROR, code, nodeId, null, message);
    }

    public static ValidationIssue errorEdge(Code code, String edgeId, String message) {
        return new ValidationIssue(Level.ERROR, code, null, edgeId, message);
    }

    public static ValidationIssue warning(Code code, String nodeId, String message) {
        return new ValidationIssue(Level.WARNING, code, nodeId, null, message);
    }

    public Level getLevel() { return level; }
    public Code getCode() { return code; }
    public String getNodeId() { return nodeId; }
    public String getEdgeId() { return edgeId; }
    public String getMessage() { return message; }
}
