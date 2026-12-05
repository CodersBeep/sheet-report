package com.sheetreport.export;

import com.sheetreport.job.JobService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExportServiceTest {
    @Test
    void triggerEnqueuesJob() {
        ExportRepository repo = mock(ExportRepository.class);
        JobService jobs = mock(JobService.class);
        when(repo.save(any(Export.class))).thenAnswer(i -> {
            Export e = i.getArgument(0);
            // Simulate DB-generated ID
            e.setId(UUID.randomUUID());
            return e;
        });
        ExportService svc = new ExportService(repo, jobs);
        Export e = svc.triggerExport(UUID.randomUUID(), UUID.randomUUID());
        assertNotNull(e.getId());
        verify(jobs).enqueue(eq("PDF_EXPORT"), anyString(), any());
    }

    @Test
    void getStatusReturnsExport() {
        ExportRepository repo = mock(ExportRepository.class);
        JobService jobs = mock(JobService.class);
        Export e = new Export();
        UUID id = UUID.randomUUID();
        e.setId(id);
        when(repo.findById(id)).thenReturn(Optional.of(e));
        ExportService svc = new ExportService(repo, jobs);
        assertEquals(id, svc.getStatus(id).getId());
    }
}