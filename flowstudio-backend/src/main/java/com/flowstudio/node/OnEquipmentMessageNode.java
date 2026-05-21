package com.flowstudio.node;

import com.flowstudio.hsms.HsmsMessage;
import com.flowstudio.hsms.HsmsServer;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Trigger node — starts an HSMS PASSIVE server on the configured port and
 * fires downstream when a data message matching the configured stream/function arrives.
 *
 * properties.port       = 5000
 * properties.stream     = 6        (-1 = any)
 * properties.function   = 11       (-1 = any)
 * properties.sessionId  = 0
 *
 * Output: {
 *   header: {stream, function, sessionId, systemBytes, wbit},
 *   body:   byte[]
 * }
 */
@Component
public class OnEquipmentMessageNode implements FlowNode {

    @Override public String getId() { return "hsms.on-equipment-message"; }

    @Override public String getDisplayName() { return "On Equipment Message"; }

    @Override
    public NodeSchema getSchema() {
        return new NodeSchema(
                "Trigger",
                Collections.<NodeSchema.PortSpec>emptyList(),
                Arrays.asList(new NodeSchema.PortSpec("out", "object")),
                Arrays.asList(
                        new NodeSchema.PropertySpec("port", "Port", "int", "5000", true),
                        new NodeSchema.PropertySpec("stream", "Stream", "int", "-1"),
                        new NodeSchema.PropertySpec("function", "Function", "int", "-1"),
                        new NodeSchema.PropertySpec("sessionId", "Session ID", "int", "0")
                )
        );
    }

    @Override
    public void execute(NodeContext ctx,
                        Map<String, Object> input,
                        Consumer<Map<String, Object>> emit) throws Exception {
        Map<String, Object> props = ctx.getProperties();
        int port = toInt(props.get("port"), 5000);
        int stream = toInt(props.get("stream"), -1);
        int function = toInt(props.get("function"), -1);
        short sessionId = (short) toInt(props.get("sessionId"), 0);

        HsmsServer server = new HsmsServer(port, sessionId, msg -> {
            if (stream >= 0 && msg.getStream() != stream) return;
            if (function >= 0 && msg.getFunction() != function) return;

            Map<String, Object> header = new LinkedHashMap<>();
            header.put("stream", msg.getStream());
            header.put("function", msg.getFunction());
            header.put("sessionId", msg.sessionId & 0xFFFF);
            header.put("systemBytes", msg.systemBytes);
            header.put("wbit", msg.isWbit());

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("header", header);
            out.put("body", msg.data);

            emit.accept(out);
        });

        server.start();
        ctx.log(LogLevel.INFO,
                "HSMS server listening on port=" + port
                + " stream=" + stream + " function=" + function);

        ctx.registerTrigger(new Trigger() {
            @Override
            public void start(Consumer<Map<String, Object>> fireCallback) {
                /* already started in execute() */
            }
            @Override
            public void stop() throws Exception {
                server.close();
            }
        });
    }

    private static int toInt(Object v, int dflt) {
        if (v == null) return dflt;
        if (v instanceof Number) return ((Number) v).intValue();
        try {
            return Integer.parseInt(String.valueOf(v).trim());
        } catch (Exception e) {
            return dflt;
        }
    }
}
