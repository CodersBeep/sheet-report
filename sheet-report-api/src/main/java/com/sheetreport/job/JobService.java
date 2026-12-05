package com.sheetreport.job;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class JobService {

    private final JobRepository repo;
    private static final int LEASE_SECONDS = 300;

    public JobService(JobRepository repo) { this.repo = repo; }

    public Job enqueue(String type, String payload, UUID workspaceId) {
        Job j = new Job();
        j.setType(type);
        j.setPayload(payload);
        j.setWorkspaceId(workspaceId);
        j.setStatus(Job.STATUS_PENDING);
        return repo.save(j);
    }

    @Transactional
    public Optional<Job> claimNext() {
        List<Job> pending = repo.findByStatusOrderByCreatedAtAsc(Job.STATUS_PENDING);
        OffsetDateTime now = OffsetDateTime.now();
        for (Job j : pending) {
            if (j.getLeaseUntil() == null || j.getLeaseUntil().isBefore(now)) {
                j.markRunning(now.plusSeconds(LEASE_SECONDS));
                return Optional.of(repo.save(j));
            }
        }
        // also reclaim expired running
        List<Job> running = repo.findByStatusOrderByCreatedAtAsc(Job.STATUS_RUNNING);
        for (Job j : running) {
            if (j.getLeaseUntil() != null && j.getLeaseUntil().isBefore(now)) {
                j.markRunning(now.plusSeconds(LEASE_SECONDS));
                return Optional.of(repo.save(j));
            }
        }
        return Optional.empty();
    }

    public Job markComplete(UUID id) {
        Job j = repo.findById(id).orElseThrow();
        j.markCompleted();
        return repo.save(j);
    }

    /** For failures that retrying cannot fix: exhausts the attempts so the job ends as FAILED. */
    public Job markFailedPermanently(UUID id, String error) {
        Job j = repo.findById(id).orElseThrow();
        j.setAttempts(j.getMaxAttempts());
        j.markFailed(error, OffsetDateTime.now());
        return repo.save(j);
    }

    public Job markFailed(UUID id, String error) {
        Job j = repo.findById(id).orElseThrow();
        boolean retry = j.markFailed(error, OffsetDateTime.now());
        return repo.save(j);
    }

    public Optional<Job> get(UUID id) { return repo.findById(id); }
}