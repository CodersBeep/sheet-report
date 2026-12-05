package com.sheetreport.branding;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class BrandingService {

    private final Map<String, BrandingConfig> brandingStorage = new ConcurrentHashMap<>();
    private final BrandingRepository repository;
    private final com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();

    public BrandingService() { this(null); }

    @org.springframework.beans.factory.annotation.Autowired
    public BrandingService(BrandingRepository repository) { this.repository = repository; }

    public BrandingConfig getBranding(String workspaceId) {
        BrandingConfig cached = brandingStorage.get(workspaceId);
        if (cached != null || repository == null) return cached;
        try {
            var entity = repository.findById(java.util.UUID.fromString(workspaceId)).orElse(null);
            if (entity == null) return null;
            BrandingConfig loaded = mapper.readValue(entity.getConfigJson(), BrandingConfig.class);
            brandingStorage.put(workspaceId, loaded);
            return loaded;
        } catch (IllegalArgumentException | com.fasterxml.jackson.core.JsonProcessingException e) {
            return null;
        }
    }

    private void persist(String workspaceId, BrandingConfig config) {
        if (repository == null) return;
        try {
            repository.save(new BrandingEntity(java.util.UUID.fromString(workspaceId), mapper.writeValueAsString(config)));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Could not serialise branding", e);
        }
    }

    public BrandingConfig setBranding(String workspaceId, BrandingConfig config) {
        if (config == null) {
            config = BrandingConfig.builder().workspaceId(workspaceId).build();
        }
        config.setWorkspaceId(workspaceId);
        persist(workspaceId, config);
        brandingStorage.put(workspaceId, config);
        return config;
    }

    public BrandingConfig updateBranding(String workspaceId, BrandingConfig config) {
        BrandingConfig existing = getBranding(workspaceId);
        if (existing == null) {
            existing = BrandingConfig.builder().workspaceId(workspaceId).build();
        }
        if (config != null) {
            if (config.getLogoUrl() != null) existing.setLogoUrl(config.getLogoUrl());
            if (config.getPrimaryColor() != null) existing.setPrimaryColor(config.getPrimaryColor());
            if (config.getSecondaryColor() != null) existing.setSecondaryColor(config.getSecondaryColor());
            if (config.getFontFamily() != null) existing.setFontFamily(config.getFontFamily());
            if (config.getThemeName() != null) existing.setThemeName(config.getThemeName());
        }
        existing.setWorkspaceId(workspaceId);
        persist(workspaceId, existing);
        brandingStorage.put(workspaceId, existing);
        return existing;
    }

    public void deleteBranding(String workspaceId) {
        brandingStorage.remove(workspaceId);
    }
}