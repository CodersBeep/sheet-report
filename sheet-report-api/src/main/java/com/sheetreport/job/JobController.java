package com.sheetreport.job;

import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/jobs")
public class JobController {

    private final JobService jobService;

    public JobController(JobService jobService) { this.jobService = jobService; }

    @GetMapping("/{id}")
    public Job status(@PathVariable UUID id) {
        return jobService.get(id).orElseThrow(() -> new RuntimeException("Job not found"));
    }
}