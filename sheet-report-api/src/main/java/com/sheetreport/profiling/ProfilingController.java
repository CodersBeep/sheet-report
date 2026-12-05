package com.sheetreport.profiling;

import com.sheetreport.common.DataTable;
import com.sheetreport.profiling.model.ColumnProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/profiling")
@RequiredArgsConstructor
public class ProfilingController {

    private final ProfilingService profilingService;

    @PostMapping("/analyze")
    public ResponseEntity<List<ColumnProfile>> analyze(@RequestBody DataTable dataTable) {
        return ResponseEntity.ok(profilingService.profile(dataTable));
    }
}
