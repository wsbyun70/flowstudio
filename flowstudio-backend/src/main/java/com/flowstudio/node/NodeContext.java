package com.flowstudio.node;

import java.util.Map;

public interface NodeContext {
    String getGraphId();

    String getNodeId();

    Map<String, Object> getProperties();

    void log(LogLevel level, String message);

    boolean isCancelled();

    void registerTrigger(Trigger trigger);
}
