package com.sheetreport.export;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PdfRenderServiceTest {

    @TempDir Path dir;

    private PdfRenderService withScript(String js, long timeout) throws Exception {
        Path script = dir.resolve("fake.js");
        Files.writeString(script, js);
        return new PdfRenderService(script.toString(), timeout);
    }

    @Test
    void noBrowserIsNotRetryableAndKeepsTheWorkersMessage() throws Exception {
        var svc = withScript("console.error('No browser available'); process.exit(3);", 20);
        var e = assertThrows(PdfRenderService.RenderException.class, () -> svc.renderToPdf(dir.resolve("a.html"), dir.resolve("a.pdf")));
        assertFalse(e.isRetryable());
        assertEquals("No browser available", e.getMessage());
    }

    @Test
    void crashIsRetryable() throws Exception {
        var svc = withScript("console.error('boom'); process.exit(4);", 20);
        var e = assertThrows(PdfRenderService.RenderException.class, () -> svc.renderToPdf(dir.resolve("a.html"), dir.resolve("a.pdf")));
        assertTrue(e.isRetryable());
    }

    @Test
    void hangingWorkerIsKilledAfterTimeout() throws Exception {
        var svc = withScript("setTimeout(() => {}, 60000);", 1);
        var e = assertThrows(PdfRenderService.RenderException.class, () -> svc.renderToPdf(dir.resolve("a.html"), dir.resolve("a.pdf")));
        assertTrue(e.getMessage().contains("timed out"));
        assertTrue(e.isRetryable());
    }

    @Test
    void successReturnsTheOutputFile() throws Exception {
        var svc = withScript("require('fs').writeFileSync(process.argv[3], '%PDF-fake');", 20);
        var out = dir.resolve("ok.pdf");
        assertEquals(out.toFile(), svc.renderToPdf(dir.resolve("a.html"), out));
        assertTrue(Files.size(out) > 0);
    }
}
