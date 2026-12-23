package com.carecompare.service;

import org.springframework.web.multipart.MultipartFile;

public interface PrescriptionExtractionService {
  record Extraction(String method, String text) {}

  Extraction extract(MultipartFile file, boolean consent);
}
