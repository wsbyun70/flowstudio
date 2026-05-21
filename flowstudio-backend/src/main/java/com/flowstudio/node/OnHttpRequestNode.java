package com.flowstudio.node;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Trigger node — opens a small HttpServer on the configured port/path. Each
 * POST request fires the downstream flow with the parsed JSON body (or
 * {raw: <text>} when the body is not valid JSON).
 *
 * properties:
 *   port = 8090
 *   path = "/trigger"
 *
 * The HTTP response is {"accepted": true} once the downstream chain has fired
 * synchronously (and any downstream emit chain finished). On error the
 * response is 500 with {"error": "..."}.
 */
@Component
public class OnHttpRequestNode implements FlowNode {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override public String getId() { return "external.on-http-request"; }

    @Override public String getDisplayName() { return "On HTTP Request"; }

    @Override
    public NodeSchema getSchema() {
        return new NodeSchema(
                "Trigger",
                Collections.<NodeSchema.PortSpec>emptyList(),
                Arrays.asList(new NodeSchema.PortSpec("out", "object")),
                Arrays.asList(
                        new NodeSchema.PropertySpec("port", "Port", "int", "8090", true),
                        new NodeSchema.PropertySpec("path", "Path", "string", "/trigger")
                )
        );
    }

    @Override
    public void execute(NodeContext ctx,
                        Map<String, Object> input,
                        Consumer<Map<String, Object>> emit) throws Exception {
        int port = toInt(ctx.getProperties().get("port"), 8090);
        String pathRaw = String.valueOf(ctx.getProperties().getOrDefault("path", "/trigger"));
        final String path = pathRaw.startsWith("/") ? pathRaw : "/" + pathRaw;

        HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        server.createContext(path, exchange -> handle(exchange, emit, ctx));
        server.start();
        ctx.log(LogLevel.INFO, "HTTP trigger listening at port=" + port + " path=" + path);

        ctx.registerTrigger(new Trigger() {
            @Override
            public void start(Consumer<Map<String, Object>> fireCallback) {
                /* already started in execute() */
            }
            @Override
            public void stop() {
                server.stop(0);
            }
        });
    }

    private static void handle(HttpExchange exchange,
                               Consumer<Map<String, Object>> emit,
                               NodeContext ctx) {
        try {
            String bodyStr = readBody(exchange);
            Map<String, Object> bodyMap;
            if (bodyStr.isEmpty()) {
                bodyMap = new HashMap<>();
            } else {
                try {
                    bodyMap = MAPPER.readValue(bodyStr,
                            new TypeReference<Map<String, Object>>() {});
                } catch (Exception e) {
                    bodyMap = new HashMap<>();
                    bodyMap.put("raw", bodyStr);
                }
            }
            emit.accept(bodyMap);
            respond(exchange, 200, "{\"accepted\":true}");
        } catch (Exception e) {
            ctx.log(LogLevel.WARN, "HTTP trigger handler error: " + e.getMessage());
            try {
                respond(exchange, 500, "{\"error\":\"" + escapeJson(e.getMessage()) + "\"}");
            } catch (IOException ignore) { /* swallow */ }
        }
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = is.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes("UTF-8");
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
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
