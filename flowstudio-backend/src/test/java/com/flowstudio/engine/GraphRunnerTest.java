package com.flowstudio.engine;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class GraphRunnerTest {

    private static final String GRAPH_ID = "test-graph-1";
    private static final String NODE_ID = "n1";

    @Autowired private GraphRunner runner;
    @Autowired private NodeRegistry registry;

    private ListAppender<ILoggingEvent> appender;
    private Logger nodeLogger;

    @BeforeEach
    void attachAppender() {
        nodeLogger = (Logger) LoggerFactory.getLogger("graph." + GRAPH_ID + "." + NODE_ID);
        appender = new ListAppender<>();
        appender.start();
        nodeLogger.addAppender(appender);
    }

    @AfterEach
    void cleanup() {
        if (nodeLogger != null && appender != null) {
            nodeLogger.detachAppender(appender);
            appender.stop();
        }
        if (runner != null && runner.isDeployed(GRAPH_ID)) {
            runner.undeploy(GRAPH_ID);
        }
    }

    @Test
    void log_node_is_registered_with_expected_id() {
        assertNotNull(registry.get("util.log"));
        assertTrue(registry.contains("util.log"));
    }

    @Test
    void deploy_triggers_log_node_with_empty_input_then_manual_fire() {
        GraphDef graph = oneLogNodeGraph("received: {msg}");

        runner.deploy(graph);
        assertTrue(runner.isDeployed(GRAPH_ID));

        // deploy() auto-fires LogNode (no inbound edges) once with empty input
        // → template "received: {msg}" stays unchanged (no msg key in input)
        assertFalse(appender.list.isEmpty(), "deploy should have triggered LogNode once");
        ILoggingEvent firstEvent = appender.list.get(0);
        assertEquals(Level.INFO, firstEvent.getLevel());
        assertEquals("received: {msg}", firstEvent.getFormattedMessage());

        // Manual fire with input → template renders msg
        Map<String, Object> input = new HashMap<>();
        input.put("msg", "hello world");
        runner.fireNode(GRAPH_ID, NODE_ID, input);

        assertEquals(2, appender.list.size());
        assertEquals("received: hello world",
                appender.list.get(1).getFormattedMessage());
    }

    @Test
    void undeploy_clears_state() {
        runner.deploy(oneLogNodeGraph("ignored"));
        assertTrue(runner.isDeployed(GRAPH_ID));
        runner.undeploy(GRAPH_ID);
        assertFalse(runner.isDeployed(GRAPH_ID));
    }

    @Test
    void unknown_node_type_throws_during_deploy() {
        GraphDef graph = new GraphDef();
        graph.setId("bad-graph");
        graph.setName("Bad");
        graph.setVersion(1);

        GraphDef.NodeDef bad = new GraphDef.NodeDef();
        bad.setId(NODE_ID);
        bad.setType("does.not.exist");
        bad.setProperties(Collections.<String, Object>emptyMap());
        graph.setNodes(Collections.singletonList(bad));
        graph.setEdges(Collections.<GraphDef.EdgeDef>emptyList());

        assertThrows(IllegalArgumentException.class, () -> runner.deploy(graph));
    }

    private static GraphDef oneLogNodeGraph(String template) {
        GraphDef graph = new GraphDef();
        graph.setId(GRAPH_ID);
        graph.setName("LogNode test");
        graph.setVersion(1);

        GraphDef.NodeDef logNode = new GraphDef.NodeDef();
        logNode.setId(NODE_ID);
        logNode.setType("util.log");
        Map<String, Object> props = new HashMap<>();
        props.put("level", "INFO");
        props.put("template", template);
        logNode.setProperties(props);

        graph.setNodes(Collections.singletonList(logNode));
        graph.setEdges(Collections.<GraphDef.EdgeDef>emptyList());
        return graph;
    }
}
