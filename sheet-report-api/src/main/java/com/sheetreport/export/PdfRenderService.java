package com.sheetreport.export;

import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

@Service
public class PdfRenderService {

    /**
     * Invokes the Node/Playwright worker script to render HTML to PDF.
     * For now returns a placeholder path; real integration documented below.
     *
     * Real integration:
     *  - Ensure node + playwright installed in sheet-report-pdf-worker
     *  - Run: node render.js <inputHtml> <outputPdf>
     */
    public File render(String html, String outputPath) throws Exception {
        Path tmp = Files.createTempFile("input", ".html");
        Files.writeString(tmp, html);
        ProcessBuilder pb = new ProcessBuilder("node",
                "../sheet-report-pdf-worker/render.js",
                tmp.toString(), outputPath);
        pb.inheritIO();
        Process p = pb.start();
        int code = p.waitFor();
        if (code != 0) throw new RuntimeException("Render failed with code " + code);
        return new File(outputPath);
    }

    /**
     * Renders an HTML file to PDF using the Playwright worker.
     * @param inputHtmlPath path to the input HTML file
     * @param outputPdfPath path where the PDF should be written
     * @return the generated PDF file
     */
    public File renderToPdf(Path inputHtmlPath, Path outputPdfPath) throws Exception {
        ProcessBuilder pb = new ProcessBuilder("node",
                "../sheet-report-pdf-worker/render.js",
                inputHtmlPath.toString(),
                outputPdfPath.toString());
        pb.inheritIO();
        Process p = pb.start();
        int code = p.waitFor();
        if (code != 0) throw new RuntimeException("Render failed with code " + code);
        return outputPdfPath.toFile();
    }
}