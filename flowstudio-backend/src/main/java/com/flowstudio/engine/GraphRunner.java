package com.flowstudio.engine;

import com.flowstudio.node.FlowNode;
import com.flowstudio.node.LogLevel;
import com.flowstudio.node.NodeContext;
import com.flowstudio.node.Trigger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Interprets a deployed graph. Nodes with no inbound edges are treated as triggers
 * — their execute() is called once at deploy time so they can register a Trigger
 * via NodeContext. Regular nodes execute each time upstream emits.
 *
 * Propagation is synchronous and recursive — adequate for PoC; production
 * implementation would use a queue/thread-pool.
 *
 * For each execute call, three lifecycle events are published via Spring
 * ApplicationEventPublisher: STARTED (before), COMPLETED (after successful emit),
 * FAILED (on exception). Consumed by ExecutionWebSocketHandler to push live
 * progress to the UI.
 */
@Component
public class GraphRunner {

    private static final Logger log = LoggerFactory.getLogger(GraphRunner.class);

    private final NodeRegistry registry;
    private final ApplicationEventPublisher publisher;
    private final Map<String, DeployedGraph> deployed = new ConcurrentHashMap<>();

    @Autowired
    public GraphRunner(NodeRegistry registry, ApplicationEventPublisher publisher) {
        this.registry = registry;
        this.publisher = publisher;
    }

    public synchronized void deploy(GraphDef graph) {
        if (graph == null || graph.getId() == null || graph.getId().isEmpty()) {
            throw new IllegalArgumentException("graph or graph.id is null");
        }
        if (deployed.containsKey(graph.getId())) {
            undeploy(graph.getId());
        }

        DeployedGraph dep = new DeployedGraph(graph);

        for (GraphDef.NodeDef n : graph.getNodes()) {
            FlowNode flowNode = registry.get(n.getType());
            dep.nodeDefs.put(n.getId(), n);
            dep.nodeImpls.put(n.getId(), flowNode);
        }
        for (GraphDef.EdgeDef e : graph.getEdges()) {
            dep.outEdges.computeIfAbsent(e.getSource(), k -> new ArrayList<>()).add(e);
        }

        deployed.put(graph.getId(), dep);
        log.info("deploy graph={} nodes={} edges={}",
                graph.getId(), graph.getNodes().size(), graph.getEdges().size());

        Set<String> hasInbound = new HashSet<>();
        for (GraphDef.EdgeDef e : graph.getEdges()) {
            hasInbound.add(e.getTarget());
        }
        for (GraphDef.NodeDef n : graph.getNodes()) {
            if (hasInbound.contains(n.getId())) continue;
            executeNode(graph.getId(), n.getId(), Collections.<String, Object>emptyMap(), dep);
        }
    }

    public synchronized void undeploy(String graphId) {
        DeployedGraph dep = deployed.remove(graphId);
        if (dep == null) return;
        dep.cancelled.set(true);
        for (Trigger t : dep.triggers) {
            try {
                t.stop();
            } catch (Exception e) {
                log.warn("trigger stop failed for graph={}", graphId, e);
            }
        }
        log.info("undeploy graph={}", graphId);
    }

    /** Propagate output from a source node along outbound edges. */
    public void fire(String graphId, String fromNodeId, Map<String, Object> output) {
        DeployedGraph dep = deployed.get(graphId);
        if (dep == null || dep.cancelled.get()) return;

        List<GraphDef.EdgeDef> outs = dep.outEdges.get(fromNodeId);
        if (outs == null || outs.isEmpty()) return;

        Map<String, Object> input = output == null ? Collections.<String, Object>emptyMap() : output;
        for (GraphDef.EdgeDef e : outs) {
            executeNode(graphId, e.getTarget(), input, dep);
        }
    }

    /**
     * Directly invoke a specific node with the provided input. Used by tests and
     * triggers (e.g. OnEquipmentMessage uses this when a message arrives).
     */
    public void fireNode(String graphId, String nodeId, Map<String, Object> input) {
        DeployedGraph dep = deployed.get(graphId);
        if (dep == null || dep.cancelled.get()) return;
        executeNode(graphId, nodeId, input == null ? Collections.<String, Object>emptyMap() : input, dep);
    }

    private void executeNode(String graphId, String nodeId,
                             Map<String, Object> input, DeployedGraph dep) {
        FlowNode impl = dep.nodeImpls.get(nodeId);
        GraphDef.NodeDef def = dep.nodeDefs.get(nodeId);
        if (impl == null || def == null) {
            throw new IllegalArgumentException("node not in graph: " + nodeId);
        }
        String nodeType = def.getType();
        NodeContextImpl ctx = new NodeContextImpl(graphId, nodeId, def.getProperties(), dep);

        publish(graphId, nodeId, nodeType, NodeExecutionEvent.Status.STARTED, input, null, null);

        AtomicReference<Map<String, Object>> capturedOutput = new AtomicReference<>();
        Consumer<Map<String, Object>> wrappedEmit = downstream -> {
            capturedOutput.set(downstream);
            fire(graphId, nodeId, downstream);
        };

        try {
            impl.execute(ctx, input, wrappedEmit);
            publish(graphId, nodeId, nodeType, NodeExecutionEvent.Status.COMPLETED,
                    input, capturedOutput.get(), null);
        } catch (Exception ex) {
            log.error("node execute failed: graph={} node={}", graphId, nodeId, ex);
            publish(graphId, nodeId, nodeType, NodeExecutionEvent.Status.FAILED,
                    input, null, ex.getMessage());
        }
    }

    private void publish(String graphId, String nodeId, String nodeType,
                         NodeExecutionEvent.Status status,
                         Map<String, Object> input, Map<String, Object> output, String error) {
        if (publisher == null) return;
        try {
            publisher.publishEvent(new NodeExecutionEvent(
                    graphId, nodeId, nodeType, status, input, output, error));
        } catch (Exception e) {
            log.debug("event publish failed (ignored)", e);
        }
    }

    public boolean isDeployed(String graphId) {
        return deployed.containsKey(graphId);
    }

    public int deployedCount() {
        return deployed.size();
    }

    static final class DeployedGraph {
        final GraphDef def;
        final Map<String, GraphDef.NodeDef> nodeDefs = new LinkedHashMap<>();
        final Map<String, FlowNode> nodeImpls = new LinkedHashMap<>();
        final Map<String, List<GraphDef.EdgeDef>> outEdges = new HashMap<>();
        final List<Trigger> triggers = new ArrayList<>();
        final AtomicBoolean cancelled = new AtomicBoolean(false);

        DeployedGraph(GraphDef def) {
            this.def = def;
        }
    }

    static final class NodeContextImpl implements NodeContext {
        private final String graphId;
        private final String nodeId;
        private final Map<String, Object> properties;
        private final DeployedGraph dep;

        NodeContextImpl(String graphId, String nodeId,
                        Map<String, Object> properties, DeployedGraph dep) {
            this.graphId = graphId;
            this.nodeId = nodeId;
            this.properties = properties == null
                    ? Collections.<String, Object>emptyMap() : properties;
            this.dep = dep;
        }

        @Override public String getGraphId() { return graphId; }
        @Override public String getNodeId() { return nodeId; }
        @Override public Map<String, Object> getProperties() { return properties; }
        @Override public boolean isCancelled() { return dep.cancelled.get(); }

        @Override
        public void log(LogLevel level, String message) {
            Logger logger = LoggerFactory.getLogger("graph." + graphId + "." + nodeId);
            switch (level) {
                case TRACE: logger.trace(message); break;
                case DEBUG: logger.debug(message); break;
                case INFO:  logger.info(message); break;
                case WARN:  logger.warn(message); break;
                case ERROR: logger.error(message); break;
            }
        }

        @Override
        public void registerTrigger(Trigger trigger) {
            synchronized (dep) {
                dep.triggers.add(trigger);
            }
        }
    }
}
