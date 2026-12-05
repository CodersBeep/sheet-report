package com.sheetreport.ingestion;

/** A problem with the uploaded file whose message is written for the user and safe to display. */
public class InvalidUploadException extends IllegalArgumentException {
    public InvalidUploadException(String message) { super(message); }
}
