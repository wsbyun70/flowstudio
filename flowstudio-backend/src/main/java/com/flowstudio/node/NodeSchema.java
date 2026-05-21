package com.flowstudio.node;

import java.util.Collections;
import java.util.List;

public final class NodeSchema {

    private final String category;
    private final List<PortSpec> inputs;
    private final List<PortSpec> outputs;
    private final List<PropertySpec> properties;

    public NodeSchema(String category,
                      List<PortSpec> inputs,
                      List<PortSpec> outputs,
                      List<PropertySpec> properties) {
        this.category = category;
        this.inputs = inputs == null ? Collections.<PortSpec>emptyList() : Collections.unmodifiableList(inputs);
        this.outputs = outputs == null ? Collections.<PortSpec>emptyList() : Collections.unmodifiableList(outputs);
        this.properties = properties == null ? Collections.<PropertySpec>emptyList() : Collections.unmodifiableList(properties);
    }

    public String getCategory() { return category; }
    public List<PortSpec> getInputs() { return inputs; }
    public List<PortSpec> getOutputs() { return outputs; }
    public List<PropertySpec> getProperties() { return properties; }

    public static final class PortSpec {
        private final String name;
        private final String dataType;

        public PortSpec(String name, String dataType) {
            this.name = name;
            this.dataType = dataType;
        }

        public String getName() { return name; }
        public String getDataType() { return dataType; }
    }

    public static final class PropertySpec {
        private final String name;
        private final String label;
        private final String type;
        private final String defaultValue;
        private final boolean required;

        public PropertySpec(String name, String label, String type, String defaultValue) {
            this(name, label, type, defaultValue, false);
        }

        public PropertySpec(String name, String label, String type, String defaultValue, boolean required) {
            this.name = name;
            this.label = label;
            this.type = type;
            this.defaultValue = defaultValue;
            this.required = required;
        }

        public String getName() { return name; }
        public String getLabel() { return label; }
        public String getType() { return type; }
        public String getDefaultValue() { return defaultValue; }
        public boolean isRequired() { return required; }
    }
}
