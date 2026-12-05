package com.sheetreport.template;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Layout templates: the report structure (sections, column choices) saved for reuse with new data. */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/templates")
public class TemplateController {

    public record TemplateSummary(String id, String name, JsonNode layout) { }
    public record SaveRequest(String name, JsonNode layout) { }

    private final TemplateRepository repository;
    private final ObjectMapper mapper;
    private final com.sheetreport.auth.CurrentWorkspace current;

    public TemplateController(TemplateRepository repository, ObjectMapper mapper, com.sheetreport.auth.CurrentWorkspace current) {
        this.current = current;
        this.repository = repository;
        this.mapper = mapper;
    }

    @GetMapping
    public List<TemplateSummary> list(@PathVariable UUID workspaceId) throws Exception {
        current.require(workspaceId);
        List<TemplateSummary> out = new java.util.ArrayList<>();
        for (TemplateEntity e : repository.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId)) {
            out.add(new TemplateSummary(e.getId().toString(), e.getName(), mapper.readTree(e.getLayoutJson())));
        }
        return out;
    }

    @PostMapping
    public ResponseEntity<TemplateSummary> save(@PathVariable UUID workspaceId, @RequestBody SaveRequest req) throws Exception {
        current.require(workspaceId);
        if (req.name() == null || req.name().isBlank() || req.layout() == null) return ResponseEntity.badRequest().build();
        TemplateEntity e = new TemplateEntity();
        e.setId(UUID.randomUUID());
        e.setWorkspaceId(workspaceId);
        e.setName(req.name().trim());
        e.setLayoutJson(mapper.writeValueAsString(req.layout()));
        repository.save(e);
        return ResponseEntity.ok(new TemplateSummary(e.getId().toString(), e.getName(), req.layout()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID workspaceId, @PathVariable UUID id) {
        current.require(workspaceId);
        return repository.findById(id).filter(e -> e.getWorkspaceId().equals(workspaceId)).map(e -> {
            repository.delete(e);
            return ResponseEntity.noContent().<Void>build();
        }).orElse(ResponseEntity.notFound().build());
    }
}
