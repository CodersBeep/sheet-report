package com.sheetreport.export;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/** Renders report HTML to PDF by running the Node/Playwright worker as a bounded child process. */
@Service
public class PdfRenderService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(PdfRenderService.class);

    /** Failure with a message safe to show users. Not retryable when the cause won't change on retry. */
    public static class RenderException extends RuntimeException {
        private final boolean retryable;
        public RenderException(String message, boolean retryable) { super(message); this.retryable = retryable; }
        public boolean isRetryable() { return retryable; }
    }

    private final String script;
    private final long timeoutSeconds;

    // @Autowired: with two constructors Spring would otherwise pick the no-argument one and ignore these settings.
    @org.springframework.beans.factory.annotation.Autowired
    public PdfRenderService(@Value("${app.export.worker-script:../sheet-report-pdf-worker/render.js}") String script,
                            @Value("${app.export.timeout-seconds:90}") long timeoutSeconds) {
        this.script = script;
        this.timeoutSeconds = timeoutSeconds;
    }

    public PdfRenderService() { this("../sheet-report-pdf-worker/render.js", 90); }

    public File renderToPdf(Path inputHtmlPath, Path outputPdfPath) {
        Process p;
        try {
            p = new ProcessBuilder("node", script, inputHtmlPath.toString(), outputPdfPath.toString())
                    .redirectErrorStream(true).start();
        } catch (java.io.IOException e) {
            throw new RenderException("Node.js is not available to run the PDF worker.", false);
        }
        try {
            // Drain output on this thread-safe path: read before waitFor so a full pipe can't block the child.
            java.util.concurrent.CompletableFuture<String> out = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try { return new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8); }
                catch (java.io.IOException e) { return ""; }
            });
            if (!p.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                throw new RenderException("PDF rendering timed out after " + timeoutSeconds + " seconds.", true);
            }
            String output = out.get(5, TimeUnit.SECONDS).trim();
            int code = p.exitValue();
            if (code != 0) log.warn("PDF worker exited with code {}. Output:\n{}", code, output.length() > 4000 ? output.substring(output.length() - 4000) : output);
            if (code == 3) throw new RenderException(lastLine(output, "No browser available for PDF rendering."), false);
            if (code != 0) throw new RenderException(lastLine(output, "PDF rendering failed (exit code " + code + ")."), true);
            return outputPdfPath.toFile();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            p.destroyForcibly();
            throw new RenderException("PDF rendering was interrupted.", true);
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            throw new RenderException("Could not read the PDF worker output.", true);
        }
    }

    private static String lastLine(String log, String fallback) {
        if (log.isBlank()) return fallback;
        String[] lines = log.split("\\R");
        return lines[lines.length - 1];
    }
}
