package com.sheetreport.branding;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/branding")
@RequiredArgsConstructor
public class BrandingController {

    private final BrandingService brandingService;
    private final com.sheetreport.auth.CurrentWorkspace current;

    @GetMapping
    public ResponseEntity<BrandingConfig> getBranding(@PathVariable java.util.UUID workspaceId) {
        current.require(workspaceId);
        BrandingConfig config = brandingService.getBranding(workspaceId.toString());
        if (config == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(config);
    }

    @PutMapping
    public ResponseEntity<BrandingConfig> putBranding(@PathVariable java.util.UUID workspaceId, @RequestBody BrandingConfig config) {
        current.require(workspaceId);
        BrandingValidator.validate(config);
        BrandingConfig saved = brandingService.setBranding(workspaceId.toString(), config);
        return ResponseEntity.ok(saved);
    }
}