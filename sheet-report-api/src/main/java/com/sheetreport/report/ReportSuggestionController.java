package com.sheetreport.report;

import com.sheetreport.report.SuggestionModels.SuggestRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** Suggests a report specification from a confirmed column mapping, and lists the starter templates. */
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportSuggestionController {

    private final ReportSuggester suggester;

    @GetMapping("/templates")
    public ResponseEntity<?> templates() { return ResponseEntity.ok(suggester.templates()); }

    @PostMapping("/suggest")
    public ResponseEntity<?> suggest(@RequestBody SuggestRequest request) {
        try {
            return ResponseEntity.ok(suggester.suggest(request.templateId(), request.columns()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
