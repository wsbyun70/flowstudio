package com.flowstudio.node;

import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * POSTs upstream input as JSON to the configured URL.
 *
 * properties.url     = "http://example.com/api/events"
 * properties.headers = {Authorization: "..."} (optional)
 *
 * Output: {status: <httpStatus>, response: <responseBody>}
 */
@Component
public class HTTPPostNode implements FlowNode {

    private final RestTemplate rest;

    public HTTPPostNode(RestTemplateBuilder builder) {
        this.rest = builder
                .setConnectTimeout(Duration.ofSeconds(5))
                .setReadTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override public String getId() { return "external.http-post"; }

    @Override public String getDisplayName() { return "HTTP Post"; }

    @Override
    public NodeSchema getSchema() {
        return new NodeSchema(
                "External",
                Arrays.asList(new NodeSchema.PortSpec("in", "object")),
                Arrays.asList(new NodeSchema.PortSpec("out", "object")),
                Arrays.asList(
                        new NodeSchema.PropertySpec("url", "URL", "string", "", true),
                        new NodeSchema.PropertySpec("headers", "Headers", "object", "{}")
                )
        );
    }

    @Override
    public void execute(NodeContext ctx,
                        Map<String, Object> input,
                        Consumer<Map<String, Object>> emit) {
        String url = String.valueOf(ctx.getProperties().get("url"));
        if (url == null || url.isEmpty() || "null".equals(url)) {
            ctx.log(LogLevel.WARN, "HTTPPost skipped — empty url");
            return;
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        Object headersProp = ctx.getProperties().get("headers");
        if (headersProp instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) headersProp).entrySet()) {
                headers.set(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
            }
        }

        Map<String, Object> body = input == null ? Collections.<String, Object>emptyMap() : input;
        HttpEntity<Map<String, Object>> req = new HttpEntity<>(body, headers);

        ResponseEntity<String> resp = rest.postForEntity(url, req, String.class);

        Map<String, Object> out = new HashMap<>();
        out.put("status", resp.getStatusCodeValue());
        out.put("response", resp.getBody());
        emit.accept(out);
    }
}
