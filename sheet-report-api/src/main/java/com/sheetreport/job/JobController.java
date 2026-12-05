package com.sheetreport.job;

import com.sheetreport.auth.CurrentWorkspace;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/jobs")
public class JobController {

    private final JobService jobService;
    private final CurrentWorkspace workspace;

    public JobController(JobService jobService, CurrentWorkspace workspace) {
        this.jobService = jobService;
        this.workspace = workspace;
    }

    @GetMapping("/{id}")
    public ResponseEntity<Job> status(@PathVariable UUID id) {
        UUID ws = workspace.id();
        return jobService.get(id).filter(j -> ws.equals(j.getWorkspaceId()))
                .map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }
}
