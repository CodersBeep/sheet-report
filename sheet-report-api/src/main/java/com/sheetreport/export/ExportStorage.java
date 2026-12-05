package com.sheetreport.export;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Local-disk home for generated PDFs. Swap for S3-compatible private storage before real customers. */
@Component
public class ExportStorage {

    private final Path dir;

    public ExportStorage(@Value("${app.export.dir:./data/exports}") String dir) {
        this.dir = Path.of(dir).toAbsolutePath().normalize();
    }

    public Path resolve(String key) {
        Path p = dir.resolve(key).normalize();
        if (!p.startsWith(dir)) throw new IllegalArgumentException("Invalid storage key");
        try { Files.createDirectories(dir); } catch (IOException e) { throw new IllegalStateException("Cannot create export directory", e); }
        return p;
    }
}
