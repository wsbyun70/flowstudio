package com.flowstudio.node;

import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Consumer;

@Component
public class LogNode implements FlowNode {

    @Override public String getId() { return "util.log"; }

    @Override public String getDisplayName() { return "Log"; }

    @Override
    public NodeSchema getSchema() {
        return new NodeSchema(
                "Util",
                Arrays.asList(new NodeSchema.PortSpec("in", "any")),
                Arrays.asList(new NodeSchema.PortSpec("out", "any")),
                Arrays.asList(
                        new NodeSchema.PropertySpec("level", "Log Level", "string", "INFO"),
                        new NodeSchema.PropertySpec("template", "Message Template", "string", "{}")
                )
        );
    }

    @Override
    public void execute(NodeContext ctx,
                        Map<String, Object> input,
                        Consumer<Map<String, Object>> emit) {
        String levelStr = String.valueOf(ctx.getProperties().getOrDefault("level", "INFO"));
        String template = String.valueOf(ctx.getProperties().getOrDefault("template", "{}"));

        LogLevel level;
        try {
            level = LogLevel.valueOf(levelStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            level = LogLevel.INFO;
        }

        ctx.log(level, render(template, input));
        emit.accept(input);
    }

    private String render(String template, Map<String, Object> input) {
        if (template == null || template.isEmpty()) {
            return String.valueOf(input);
        }
        String result = template.replace("{}", String.valueOf(input));
        if (input != null) {
            for (Map.Entry<String, Object> e : input.entrySet()) {
                result = result.replace("{" + e.getKey() + "}", String.valueOf(e.getValue()));
            }
        }
        return result;
    }
}
