package com.carecompare.service;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.net.http.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;

class DocumentReaderTest {
  @Test
  void consentAndFailure() throws Exception {
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    DocumentReader.Transport client =
        (request, handler) -> {
          calls.incrementAndGet();
          throw new IOException();
        };
    var reader =
        new DocumentReader(
            new ObjectMapper(),
            "https://example.invalid/ocr",
            "test",
            DataSize.ofMegabytes(5),
            client);
    var out = new ByteArrayOutputStream();
    javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(4, 4, 1), "jpeg", out);
    var file = new MockMultipartFile("file", "doc.jpg", "image/jpeg", out.toByteArray());
    assertEquals("MANUAL", reader.extract(file, false).method());
    assertEquals(0, calls.get());

    assertEquals("MANUAL", reader.extract(file, true).method());
    assertEquals(1, calls.get());
  }
}
