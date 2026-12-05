package com.sheetreport.branding;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BrandingServiceTest {

    @Test
    void testSetAndGetBranding() {
        BrandingService service = new BrandingService();
        BrandingConfig config = BrandingConfig.builder()
                .logoUrl("http://logo.png")
                .primaryColor("#111")
                .secondaryColor("#222")
                .fontFamily("Inter")
                .themeName("dark")
                .build();

        BrandingConfig saved = service.setBranding("ws1", config);
        assertNotNull(saved);
        assertEquals("ws1", saved.getWorkspaceId());

        BrandingConfig retrieved = service.getBranding("ws1");
        assertNotNull(retrieved);
        assertEquals("http://logo.png", retrieved.getLogoUrl());
        assertEquals("#111", retrieved.getPrimaryColor());
        assertEquals("Inter", retrieved.getFontFamily());
    }

    @Test
    void testGetBrandingMissingReturnsNull() {
        BrandingService service = new BrandingService();
        assertNull(service.getBranding("nope"));
    }

    @Test
    void testUpdateBrandingPartial() {
        BrandingService service = new BrandingService();
        service.setBranding("ws1", BrandingConfig.builder()
                .logoUrl("http://logo.png").primaryColor("#111").build());

        BrandingConfig update = BrandingConfig.builder().primaryColor("#999").build();
        BrandingConfig result = service.updateBranding("ws1", update);
        assertEquals("#999", result.getPrimaryColor());
        assertEquals("http://logo.png", result.getLogoUrl());
    }

    @Test
    void testUpdateBrandingCreatesIfMissing() {
        BrandingService service = new BrandingService();
        BrandingConfig result = service.updateBranding("ws2", BrandingConfig.builder().themeName("light").build());
        assertNotNull(result);
        assertEquals("ws2", result.getWorkspaceId());
        assertEquals("light", result.getThemeName());
    }

    @Test
    void testDeleteBranding() {
        BrandingService service = new BrandingService();
        service.setBranding("ws1", BrandingConfig.builder().build());
        service.deleteBranding("ws1");
        assertNull(service.getBranding("ws1"));
    }
}