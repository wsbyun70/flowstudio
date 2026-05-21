package com.flowstudio.node;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Long-lived listener registered by a trigger node (e.g. OnEquipmentMessage).
 * GraphRunner stops it during undeploy().
 */
public interface Trigger {
    void start(Consumer<Map<String, Object>> fireCallback) throws Exception;

    void stop() throws Exception;
}
