package com.sheetreport.job;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JobServiceTest {

    @Test
    void enqueueCreatesPending() {
        JobRepository repo = mock(JobRepository.class);
        when(repo.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));
        JobService svc = new JobService(repo);
        Job j = svc.enqueue("PDF_EXPORT", "{}", UUID.randomUUID());
        assertEquals("PENDING", j.getStatus());
        assertEquals("PDF_EXPORT", j.getType());
    }

    @Test
    void markCompleteSetsStatus() {
        JobRepository repo = mock(JobRepository.class);
        Job j = new Job();
        j.setId(UUID.randomUUID());
        j.setStatus(Job.STATUS_RUNNING);
        when(repo.findById(j.getId())).thenReturn(Optional.of(j));
        when(repo.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));
        JobService svc = new JobService(repo);
        Job done = svc.markComplete(j.getId());
        assertEquals("COMPLETED", done.getStatus());
    }

    @Test
    void markFailedRetriesWhenAttemptsBelowMax() {
        JobRepository repo = mock(JobRepository.class);
        Job j = new Job();
        j.setId(UUID.randomUUID());
        j.setStatus(Job.STATUS_RUNNING);
        j.setAttempts(1);
        j.setMaxAttempts(3);
        when(repo.findById(j.getId())).thenReturn(Optional.of(j));
        when(repo.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));
        JobService svc = new JobService(repo);
        Job failed = svc.markFailed(j.getId(), "boom");
        assertEquals("PENDING", failed.getStatus());
    }
}