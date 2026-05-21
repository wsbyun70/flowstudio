package com.flowstudio.engine;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

@Component
public class GraphRepository {

    private static final Logger log = LoggerFactory.getLogger(GraphRepository.class);

    private final ObjectMapper mapper = new ObjectMapper();
    private final String graphsDir;

    public GraphRepository(@Value("${flowstudio.graphs-dir:graphs}") String graphsDir) {
        this.graphsDir = graphsDir;
    }

    public void save(GraphDef graph) throws IOException {
        if (graph == null || graph.getId() == null || graph.getId().isEmpty()) {
            throw new IllegalArgumentException("graph or graph.id is null");
        }
        Path dir = Paths.get(graphsDir);
        Files.createDirectories(dir);
        File file = dir.resolve(graph.getId() + ".json").toFile();
        mapper.writerWithDefaultPrettyPrinter().writeValue(file, graph);
        log.debug("saved graph={} to {}", graph.getId(), file);
    }

    public GraphDef load(String graphId) throws IOException {
        Path file = Paths.get(graphsDir, graphId + ".json");
        if (!Files.exists(file)) return null;
        return mapper.readValue(file.toFile(), GraphDef.class);
    }

    public List<GraphDef> listAll() throws IOException {
        Path dir = Paths.get(graphsDir);
        if (!Files.exists(dir)) return Collections.emptyList();
        List<GraphDef> result = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : s.filter(p -> p.toString().endsWith(".json")).toArray(Path[]::new)) {
                result.add(mapper.readValue(p.toFile(), GraphDef.class));
            }
        }
        return result;
    }

    public boolean delete(String graphId) throws IOException {
        Path file = Paths.get(graphsDir, graphId + ".json");
        return Files.deleteIfExists(file);
    }
}
