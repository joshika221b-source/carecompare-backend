package com.carecompare.service;

import static org.springframework.http.HttpStatus.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DocumentReader implements PrescriptionExtractionService {
  private final ObjectMapper json;
  private final String url, key;
  private final long limit;

  @org.springframework.beans.factory.annotation.Autowired
  public DocumentReader(
      ObjectMapper json,
      @Value("${OCR_API_URL:}") String url,
      @Value("${OCR_API_KEY:}") String key,
      @Value("${MAX_UPLOAD_SIZE:5MB}") DataSize size) {
    this(
        json,
        url,
        key,
        size,
        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()::send);
  }

  DocumentReader(ObjectMapper json, String url, String key, DataSize size, Transport client) {
    this.json = json;
    this.url = url;
    this.key = key;
    limit = size.toBytes();
    this.client = client;
  }

  interface Transport {
    HttpResponse<InputStream> send(
        HttpRequest request, HttpResponse.BodyHandler<InputStream> handler)
        throws IOException, InterruptedException;
  }

  private final Transport client;

  private Optional<String> external(byte[] bytes, String mime) {
    try {
      URI uri = URI.create(url);
      if (!"https".equalsIgnoreCase(uri.getScheme())) return Optional.empty();
      HttpRequest request =
          HttpRequest.newBuilder(uri)
              .timeout(Duration.ofSeconds(12))
              .header("Authorization", "Bearer " + key)
              .header("Content-Type", mime)
              .POST(HttpRequest.BodyPublishers.ofByteArray(bytes))
              .build();
      var result = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
      try (var in = result.body()) {
        if (result.statusCode() != 200) return Optional.empty();
        byte[] body =
            java.util.concurrent.CompletableFuture.supplyAsync(
                    () -> {
                      try {
                        return in.readNBytes(262145);
                      } catch (IOException ex) {
                        throw new UncheckedIOException(ex);
                      }
                    })
                .get(8, java.util.concurrent.TimeUnit.SECONDS);
        if (body.length <= 262144) {
          var text = json.readTree(body).path("text");
          if (text.isTextual() && !text.asText().isBlank() && text.asText().length() <= 50000)
            return Optional.of(text.asText());
        }
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (Exception ignored) {
    }
    return Optional.empty();
  }

  public Extraction extract(MultipartFile file, boolean consent) {
    if (file.isEmpty()) throw new ResponseStatusException(BAD_REQUEST, "Empty document");
    if (file.getSize() > limit) throw new ResponseStatusException(PAYLOAD_TOO_LARGE);
    String mime = Objects.toString(file.getContentType(), "").toLowerCase(Locale.ROOT);
    if (mime.equals("image/jpg")) mime = "image/jpeg";
    byte[] bytes;
    String local = "";
    try {
      bytes = file.getBytes();
      if (mime.equals("application/pdf")) {
        if (!Arrays.equals(
            Arrays.copyOf(bytes, 5), "%PDF-".getBytes(java.nio.charset.StandardCharsets.US_ASCII)))
          throw new ResponseStatusException(UNSUPPORTED_MEDIA_TYPE);
        try (var doc = Loader.loadPDF(bytes)) {
          if (doc.isEncrypted() || doc.getNumberOfPages() < 1 || doc.getNumberOfPages() > 5)
            throw new ResponseStatusException(BAD_REQUEST, "Only 1-5 unencrypted pages supported");
          var out =
              new StringWriter() {
                public void write(String s, int off, int len) {
                  if (getBuffer().length() + len > 50000) throw new IllegalArgumentException();
                  super.write(s, off, len);
                }

                public void write(char[] s, int off, int len) {
                  if (getBuffer().length() + len > 50000) throw new IllegalArgumentException();
                  super.write(s, off, len);
                }

                public void write(String s) {
                  write(s, 0, s.length());
                }
              };
          new PDFTextStripper().writeText(doc, out);
          local = out.toString();
        }
      } else {
        if (!Set.of("image/png", "image/jpeg").contains(mime))
          throw new ResponseStatusException(UNSUPPORTED_MEDIA_TYPE);
        try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
          var readers = ImageIO.getImageReaders(in);
          if (!readers.hasNext()) throw new ResponseStatusException(UNSUPPORTED_MEDIA_TYPE);
          var reader = readers.next();
          try {
            if (!mime.equalsIgnoreCase("image/" + reader.getFormatName()))
              throw new ResponseStatusException(UNSUPPORTED_MEDIA_TYPE);
            reader.setInput(in, true, true);
            int w = reader.getWidth(0), h = reader.getHeight(0);
            if (w > 6000 || h > 6000 || (long) w * h > 12000000)
              throw new ResponseStatusException(BAD_REQUEST, "Image dimensions too large");
            reader.addIIOReadWarningListener(
                (source, warning) -> {
                  throw new IllegalArgumentException();
                });
            reader.read(0).flush();
          } finally {
            reader.dispose();
          }
        }
      }
    } catch (ResponseStatusException e) {
      throw e;
    } catch (Exception e) {
      throw new ResponseStatusException(BAD_REQUEST, "Invalid document");
    }
    if (consent && !url.isBlank() && !key.isBlank()) {
      var text = external(bytes, mime);
      if (text.isPresent()) return new Extraction("EXTERNAL_OCR", text.get());
    }
    return local.isBlank() ? new Extraction("MANUAL", "") : new Extraction("LOCAL_PDF", local);
  }
}
