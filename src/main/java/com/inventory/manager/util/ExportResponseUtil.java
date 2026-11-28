package com.inventory.manager.util;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;

public final class ExportResponseUtil {

    private static final MediaType TEXT_CSV_UTF8 = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private ExportResponseUtil() {
    }

    public static ResponseEntity<byte[]> csvAttachment(String csv, String filename) {
        return attachment(csv.getBytes(StandardCharsets.UTF_8), TEXT_CSV_UTF8, filename);
    }

    public static ResponseEntity<byte[]> pdfAttachment(byte[] pdfBytes, String filename) {
        return attachment(pdfBytes, MediaType.APPLICATION_PDF, filename);
    }

    private static ResponseEntity<byte[]> attachment(byte[] body, MediaType contentType, String filename) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(contentType);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build());
        return ResponseEntity.ok().headers(headers).body(body);
    }
}
