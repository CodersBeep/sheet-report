package com.sheetreport.branding;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class BrandingService {

    private final Map<String, BrandingConfig> brandingStorage = new ConcurrentHashMap<>();

    public BrandingConfig getBranding(String workspaceId) {
        return brandingStorage.get(workspaceId);
    }

    public BrandingConfig setBranding(String workspaceId, BrandingConfig config) {
        if (config == null) {
            config = BrandingConfig.builder().workspaceId(workspaceId).build();
        }
        config.setWorkspaceId(workspaceId);
        brandingStorage.put(workspaceId, config);
        return config;
    }

    public BrandingConfig updateBranding(String workspaceId, BrandingConfig config) {
        BrandingConfig existing = brandingStorage.get(workspaceId);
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
        brandingStorage.put(workspaceId, existing);
        return existing;
    }

    public void deleteBranding(String workspaceId) {
        brandingStorage.remove(workspaceId);
    }
}