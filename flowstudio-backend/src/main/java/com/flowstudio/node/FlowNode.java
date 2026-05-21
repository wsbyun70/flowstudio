package com.flowstudio.node;

import java.util.Map;
import java.util.function.Consumer;

public interface FlowNode {

    String getId();

    String getDisplayName();

    NodeSchema getSchema();

    void execute(NodeContext ctx,
                 Map<String, Object> input,
                 Consumer<Map<String, Object>> emit) throws Exception;
}
