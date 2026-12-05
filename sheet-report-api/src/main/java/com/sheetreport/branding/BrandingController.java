package com.sheetreport.branding;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/branding")
@RequiredArgsConstructor
public class BrandingController {

    private final BrandingService brandingService;

    @GetMapping
    public ResponseEntity<BrandingConfig> getBranding(@PathVariable String workspaceId) {
        BrandingConfig config = brandingService.getBranding(workspaceId);
        if (config == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(config);
    }

    @PutMapping
    public ResponseEntity<BrandingConfig> putBranding(@PathVariable String workspaceId, @RequestBody BrandingConfig config) {
        BrandingConfig saved = brandingService.setBranding(workspaceId, config);
        return ResponseEntity.ok(saved);
    }
}