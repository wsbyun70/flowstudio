package com.flowstudio.engine;

import java.util.Collections;
import java.util.List;
import java.util.Map;

public class GraphDef {

    private String id;
    private String name;
    private int version;
    private String owner;
    private List<NodeDef> nodes = Collections.emptyList();
    private List<EdgeDef> edges = Collections.emptyList();

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public int getVersion() { return version; }
    public void setVersion(int version) { this.version = version; }

    public String getOwner() { return owner; }
    public void setOwner(String owner) { this.owner = owner; }

    public List<NodeDef> getNodes() { return nodes; }
    public void setNodes(List<NodeDef> nodes) {
        this.nodes = nodes == null ? Collections.<NodeDef>emptyList() : nodes;
    }

    public List<EdgeDef> getEdges() { return edges; }
    public void setEdges(List<EdgeDef> edges) {
        this.edges = edges == null ? Collections.<EdgeDef>emptyList() : edges;
    }

    public static class NodeDef {
        private String id;
        private String type;
        private Map<String, Object> properties = Collections.emptyMap();
        private Map<String, Object> position;

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }

        public String getType() { return type; }
        public void setType(String type) { this.type = type; }

        public Map<String, Object> getProperties() { return properties; }
        public void setProperties(Map<String, Object> properties) {
            this.properties = properties == null ? Collections.<String, Object>emptyMap() : properties;
        }

        public Map<String, Object> getPosition() { return position; }
        public void setPosition(Map<String, Object> position) { this.position = position; }
    }

    public static class EdgeDef {
        private String id;
        private String source;
        private String sourcePort;
        private String target;
        private String targetPort;

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }

        public String getSource() { return source; }
        public void setSource(String source) { this.source = source; }

        public String getSourcePort() { return sourcePort; }
        public void setSourcePort(String sourcePort) { this.sourcePort = sourcePort; }

        public String getTarget() { return target; }
        public void setTarget(String target) { this.target = target; }

        public String getTargetPort() { return targetPort; }
        public void setTargetPort(String targetPort) { this.targetPort = targetPort; }
    }
}
