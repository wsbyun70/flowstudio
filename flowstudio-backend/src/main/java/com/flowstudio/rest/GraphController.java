package com.flowstudio.rest;

import com.flowstudio.engine.GraphDef;
import com.flowstudio.engine.GraphRepository;
import com.flowstudio.engine.GraphRunner;
import com.flowstudio.engine.GraphValidator;
import com.flowstudio.engine.ValidationResult;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Graph CRUD + deploy/undeploy.
 *
 * Authorization rules:
 *   - ADMIN: full access to every graph
 *   - USER:  can read/write/deploy graphs they own (owner = current username)
 *
 * Backward compat: graphs with owner=null are treated as public — any
 * authenticated user can access. On PUT/save the owner is always overwritten
 * with the current username (USER cannot impersonate a different owner).
 *
 * Graph id is restricted to [A-Za-z0-9._-]{1,64} to prevent path traversal
 * since ids are used as file names by GraphRepository.
 */
@RestController
@RequestMapping("/api/graphs")
public class GraphController {

    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private final GraphRepository repo;
    private final GraphRunner runner;
    private final GraphValidator validator;

    public GraphController(GraphRepository repo, GraphRunner runner, GraphValidator validator) {
        this.repo = repo;
        this.runner = runner;
        this.validator = validator;
    }

    @PostMapping("/validate")
    public ValidationResult validateBody(@RequestBody GraphDef graph) {
        return validator.validate(graph);
    }

    @GetMapping
    public List<GraphDef> list(Authentication auth) throws IOException {
        boolean admin = isAdmin(auth);
        String user = auth.getName();
        List<GraphDef> all = repo.listAll();
        if (admin) return all;
        List<GraphDef> mine = new ArrayList<>();
        for (GraphDef g : all) {
            if (g.getOwner() == null || g.getOwner().equals(user)) mine.add(g);
        }
        return mine;
    }

    @GetMapping("/{id}")
    public ResponseEntity<GraphDef> load(@PathVariable String id, Authentication auth) throws IOException {
        validateId(id);
        GraphDef g = repo.load(id);
        if (g == null) return ResponseEntity.notFound().build();
        ensureCanAccess(g, auth);
        return ResponseEntity.ok(g);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Map<String, Object>> save(@PathVariable String id,
                                                    @RequestBody GraphDef graph,
                                                    Authentication auth) throws IOException {
        validateId(id);
        GraphDef existing = repo.load(id);
        if (existing != null) ensureCanAccess(existing, auth);

        graph.setId(id);
        graph.setOwner(auth.getName());
        repo.save(graph);
        Map<String, Object> out = new HashMap<>();
        out.put("id", id);
        out.put("owner", graph.getOwner());
        out.put("nodes", graph.getNodes().size());
        out.put("edges", graph.getEdges().size());
        out.put("validation", validator.validate(graph));
        return ResponseEntity.ok(out);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id, Authentication auth) throws IOException {
        validateId(id);
        GraphDef existing = repo.load(id);
        if (existing == null) return ResponseEntity.notFound().build();
        ensureCanAccess(existing, auth);
        if (runner.isDeployed(id)) {
            runner.undeploy(id);
        }
        boolean removed = repo.delete(id);
        return removed ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @PostMapping("/{id}/deploy")
    public ResponseEntity<Map<String, Object>> deploy(@PathVariable String id,
                                                       Authentication auth) throws IOException {
        validateId(id);
        GraphDef g = repo.load(id);
        if (g == null) return ResponseEntity.notFound().build();
        ensureCanAccess(g, auth);

        ValidationResult vr = validator.validate(g);
        Map<String, Object> out = new HashMap<>();
        out.put("id", id);
        out.put("validation", vr);
        if (!vr.isValid()) {
            out.put("deployed", false);
            return ResponseEntity.badRequest().body(out);
        }
        runner.deploy(g);
        out.put("deployed", true);
        return ResponseEntity.ok(out);
    }

    @PostMapping("/{id}/undeploy")
    public ResponseEntity<Map<String, Object>> undeploy(@PathVariable String id,
                                                         Authentication auth) throws IOException {
        validateId(id);
        GraphDef g = repo.load(id);
        if (g != null) ensureCanAccess(g, auth);
        runner.undeploy(id);
        Map<String, Object> out = new HashMap<>();
        out.put("id", id);
        out.put("deployed", false);
        return ResponseEntity.ok(out);
    }

    @GetMapping("/{id}/status")
    public ResponseEntity<Map<String, Object>> status(@PathVariable String id,
                                                       Authentication auth) throws IOException {
        validateId(id);
        GraphDef g = repo.load(id);
        if (g != null) ensureCanAccess(g, auth);
        Map<String, Object> out = new HashMap<>();
        out.put("id", id);
        out.put("deployed", runner.isDeployed(id));
        return ResponseEntity.ok(out);
    }

    /* ---------- authz helpers ---------- */

    private static boolean isAdmin(Authentication auth) {
        if (auth == null) return false;
        for (GrantedAuthority a : auth.getAuthorities()) {
            if ("ROLE_ADMIN".equals(a.getAuthority())) return true;
        }
        return false;
    }

    private static void ensureCanAccess(GraphDef g, Authentication auth) {
        if (isAdmin(auth)) return;
        if (g.getOwner() == null) return; // public legacy graph
        if (auth != null && auth.getName().equals(g.getOwner())) return;
        throw new AccessDeniedException("Not the owner of graph " + g.getId());
    }

    private static void validateId(String id) {
        if (id == null || !SAFE_ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid graph id: " + id);
        }
    }
}
