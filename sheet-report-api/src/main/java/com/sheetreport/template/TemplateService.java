package com.sheetreport.template;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class TemplateService {

    private final Map<String, TemplateDefinition> templateStorage = new ConcurrentHashMap<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TemplateDefinition {
        private String id;
        private String name;
        private Map<String, Object> mappingJson;
        private Map<String, Object> layoutJson;
    }

    public String saveTemplate(String name, Map<String, Object> mappingJson, Map<String, Object> layoutJson) {
        String id = UUID.randomUUID().toString();
        TemplateDefinition template = TemplateDefinition.builder()
                .id(id)
                .name(name)
                .mappingJson(mappingJson)
                .layoutJson(layoutJson)
                .build();
        templateStorage.put(id, template);
        return id;
    }

    public TemplateDefinition getTemplate(String id) {
        return templateStorage.get(id);
    }

    public Map<String, Object> applyTemplate(String id, Map<String, Object> sourceData) {
        TemplateDefinition template = getTemplate(id);
        if (template == null) {
            throw new IllegalArgumentException("Template not found: " + id);
        }
        // Apply saved mapping/layout logic to source data
        return Map.of(
            "templateId", id,
            "appliedMapping", template.getMappingJson(),
            "appliedLayout", template.getLayoutJson(),
            "data", sourceData
        );
    }
}
