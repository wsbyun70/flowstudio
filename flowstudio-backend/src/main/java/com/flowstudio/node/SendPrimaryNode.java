package com.flowstudio.node;

import com.flowstudio.hsms.HsmsClient;
import com.flowstudio.hsms.HsmsConnectionPool;
import com.flowstudio.hsms.HsmsMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Sends an HSMS primary data message and optionally waits for the matching reply.
 *
 * properties:
 *   host, port, sessionId   — target equipment connection
 *   stream, function        — SECS-II S/F (e.g. 2/41 = RCMD)
 *   wbit                    — "true" if a reply is expected (sets W bit on header byte 2)
 *   replyTimeoutMs          — how long to wait for the reply (when wbit=true)
 *   bodyHex                 — outbound body as hex string (e.g. "0102FF"). Used if input.body is absent.
 *
 * input (optional):
 *   body: byte[] — overrides bodyHex when present
 *
 * output:
 *   {sent: true, systemBytes, stream, function,
 *    reply: {stream, function, systemBytes, body}|null,
 *    replyTimeout: boolean}
 */
@Component
public class SendPrimaryNode implements FlowNode {

    private final HsmsConnectionPool pool;

    @Autowired
    public SendPrimaryNode(HsmsConnectionPool pool) {
        this.pool = pool;
    }

    @Override public String getId() { return "hsms.send-primary"; }

    @Override public String getDisplayName() { return "Send Primary"; }

    @Override
    public NodeSchema getSchema() {
        return new NodeSchema(
                "HSMS",
                Arrays.asList(new NodeSchema.PortSpec("in", "any")),
                Arrays.asList(new NodeSchema.PortSpec("out", "object")),
                Arrays.asList(
                        new NodeSchema.PropertySpec("host", "Host", "string", "127.0.0.1", true),
                        new NodeSchema.PropertySpec("port", "Port", "int", "5000", true),
                        new NodeSchema.PropertySpec("sessionId", "Session ID", "int", "0"),
                        new NodeSchema.PropertySpec("stream", "Stream", "int", "2"),
                        new NodeSchema.PropertySpec("function", "Function", "int", "41"),
                        new NodeSchema.PropertySpec("wbit", "Wait for Reply", "string", "true"),
                        new NodeSchema.PropertySpec("replyTimeoutMs", "Reply Timeout (ms)", "int", "5000"),
                        new NodeSchema.PropertySpec("bodyHex", "Body (hex)", "string", "")
                )
        );
    }

    @Override
    public void execute(NodeContext ctx,
                        Map<String, Object> input,
                        Consumer<Map<String, Object>> emit) throws Exception {
        Map<String, Object> props = ctx.getProperties();
        String host = String.valueOf(props.getOrDefault("host", "127.0.0.1"));
        int port = toInt(props.get("port"), 5000);
        short sessionId = (short) toInt(props.get("sessionId"), 0);
        int stream = toInt(props.get("stream"), 2);
        int function = toInt(props.get("function"), 41);
        boolean wbit = toBool(props.get("wbit"), true);
        int timeoutMs = toInt(props.get("replyTimeoutMs"), 5000);

        byte[] body = resolveBody(input, props);

        HsmsClient client = pool.connect(ctx.getGraphId(), host, port, sessionId);
        if (!client.awaitSelected(2000)) {
            throw new IllegalStateException("HSMS not selected (host=" + host + " port=" + port + ")");
        }

        int sb = client.nextSystemBytes();
        byte hb2 = (byte) ((stream & 0x7F) | (wbit ? 0x80 : 0));
        byte hb3 = (byte) (function & 0xFF);
        HsmsMessage msg = new HsmsMessage(sessionId, hb2, hb3, (byte) 0,
                HsmsMessage.SType_DataMessage, sb, body);

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("systemBytes", sb);
        output.put("stream", stream);
        output.put("function", function);

        if (wbit) {
            BlockingQueue<HsmsMessage> replies = new ArrayBlockingQueue<>(1);
            HsmsClient.DataMessageListener listener = reply -> {
                if (reply.systemBytes == sb) replies.offer(reply);
            };
            pool.addListener(ctx.getGraphId(), listener);
            try {
                client.sendDataMessage(msg);
                output.put("sent", true);
                HsmsMessage rsp = replies.poll(timeoutMs, TimeUnit.MILLISECONDS);
                if (rsp != null) {
                    Map<String, Object> replyMap = new LinkedHashMap<>();
                    replyMap.put("stream", rsp.getStream());
                    replyMap.put("function", rsp.getFunction());
                    replyMap.put("systemBytes", rsp.systemBytes);
                    replyMap.put("body", rsp.data);
                    output.put("reply", replyMap);
                    output.put("replyTimeout", false);
                } else {
                    output.put("reply", null);
                    output.put("replyTimeout", true);
                }
            } finally {
                pool.removeListener(ctx.getGraphId(), listener);
            }
        } else {
            client.sendDataMessage(msg);
            output.put("sent", true);
            output.put("reply", null);
            output.put("replyTimeout", false);
        }

        emit.accept(output);
    }

    private static byte[] resolveBody(Map<String, Object> input, Map<String, Object> props) {
        if (input != null) {
            Object b = input.get("body");
            if (b instanceof byte[]) return (byte[]) b;
        }
        String hex = String.valueOf(props.getOrDefault("bodyHex", ""));
        if (hex == null || hex.isEmpty() || "null".equals(hex)) return new byte[0];
        return parseHex(hex);
    }

    private static byte[] parseHex(String hex) {
        String clean = hex.replaceAll("\\s+", "");
        if (clean.length() % 2 != 0) {
            throw new IllegalArgumentException("Body hex must have even length: " + hex);
        }
        byte[] out = new byte[clean.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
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

    private static boolean toBool(Object v, boolean dflt) {
        if (v == null) return dflt;
        if (v instanceof Boolean) return (Boolean) v;
        String s = String.valueOf(v).trim().toLowerCase();
        if (s.isEmpty() || "null".equals(s)) return dflt;
        return "true".equals(s) || "1".equals(s) || "yes".equals(s);
    }
}
