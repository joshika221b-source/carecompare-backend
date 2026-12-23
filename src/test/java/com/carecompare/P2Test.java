package com.carecompare;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.fasterxml.jackson.databind.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {"OCR_API_URL=", "OCR_API_KEY=", "EXTRACT_LIMIT=20"})
@AutoConfigureMockMvc
@ActiveProfiles("demo")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class P2Test {
  static EmbeddedPostgres pg;
  static String url;

  @DynamicPropertySource
  static void config(DynamicPropertyRegistry r) throws Exception {
    pg = EmbeddedPostgres.builder().start();
    url = pg.getJdbcUrl("postgres", "postgres");
    r.add("spring.datasource.url", () -> url);
    r.add("spring.datasource.username", () -> "postgres");
    r.add("spring.datasource.password", () -> "");
    r.add("JWT_SECRET", () -> UUID.randomUUID().toString());
  }

  @AfterAll
  static void close() throws Exception {
    if (pg != null) pg.close();
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate db;
  @Autowired ObjectMapper json;
  @Autowired JwtEncoder encoder;

  JsonNode call(int expected, String method, String path, String token, String body)
      throws Exception {
    var req = request(HttpMethod.valueOf(method), "/api/" + path);
    if (token != null) req.header("Authorization", "Bearer " + token);
    if (body != null) req.contentType("application/json").content(body);
    var res = mvc.perform(req).andReturn().getResponse();
    assertEquals(expected, res.getStatus(), path);
    return json.readTree(res.getContentAsByteArray());
  }

  String login(String name) throws Exception {
    return call(
            200,
            "POST",
            "auth/login",
            null,
            "{\"email\":\"" + name + "@carecompare.com\",\"password\":\"DemoCare!42\"}")
        .get("accessToken")
        .asText();
  }

  String patient, admin, other, root;

  @BeforeAll
  void init() throws Exception {
    call(
        201,
        "POST",
        "auth/register",
        null,
        "{\"email\":\"two@carecompare.com\",\"phone\":\"9876543210\",\"password\":\"DemoCare!42\",\"fullName\":\"Patient"
            + " Two\"}");
    patient = login("patient");
    other = login("two");
    admin = login("labadmin");
    root = login("superadmin");
  }

  long slot(int lab, int day) {
    return db.queryForObject(
        "insert into appointment_slots(lab_id,start_time,end_time) select ?,t,t+interval '1 hour'"
            + " from (select date_trunc('day',now())+?*interval '1 day' t) q returning id",
        Long.class,
        lab,
        day);
  }

  long book(long slot) throws Exception {
    return call(201, "POST", "appointments", patient, "{\"slotId\":" + slot + ",\"testIds\":[1]}")
        .get("id")
        .asLong();
  }

  void status(long id, String state) throws Exception {
    call(
        200,
        "PATCH",
        "admin/appointments/" + id + "/status",
        admin,
        "{\"status\":\"" + state + "\"}");
  }

  String group(long a, long b) {
    return "{\"bookings\":[{\"slotId\":"
        + b
        + ",\"labId\":2,\"diagnosticTestIds\":[2]},{\"slotId\":"
        + a
        + ",\"labId\":1,\"diagnosticTestIds\":[1]}]}";
  }

  @Test
  void upgradeV4() {
    var locations =
        new String[] {"classpath:db/migration", "classpath:db/demo", "classpath:db/advanced"};
    var before =
        Flyway.configure()
            .dataSource(url, "postgres", "")
            .schemas("previous")
            .locations(locations)
            .target("4")
            .load();
    assertEquals(4, before.migrate().migrationsExecuted);
    assertEquals(
        2,
        Flyway.configure()
            .dataSource(url, "postgres", "")
            .schemas("previous")
            .locations(locations)
            .load()
            .migrate()
            .migrationsExecuted);
    assertEquals(
        19,
        db.queryForObject(
            "select count(*) from information_schema.tables where table_schema='previous' and"
                + " table_name<>'flyway_schema_history'",
            Integer.class));
  }

  @Test
  void groups() throws Exception {
    long a = slot(1, 21), b = slot(2, 22);
    String body = group(a, b);
    call(404, "POST", "appointments/multi-book", patient, group(a, 999999));
    call(409, "POST", "appointments/multi-book", patient, group(a, slot(2, 21)));
    call(400, "POST", "appointments/multi-book", patient, body.replace("[2]", "[1]"));
    assertEquals(
        0,
        db.queryForObject(
            "select count(*) from appointments where slot_id in (?,?)", Integer.class, a, b));
    assertEquals(
        0,
        db.queryForObject(
            "select count(*) from notifications where reference_type='APPOINTMENT' and reference_id"
                + " not in(select id from appointments)",
            Integer.class));
    var saved = call(200, "POST", "appointments/multi-book", patient, body);
    assertEquals(2, saved.get("appointments").size());
    assertEquals(saved, call(200, "POST", "appointments/multi-book", patient, body));
    call(409, "POST", "appointments/multi-book", other, body);
  }

  @Test
  void race() throws Exception {
    long a = slot(1, 23), b = slot(2, 24);
    String body = group(a, b);
    var barrier = new CyclicBarrier(2);
    try (var pool = Executors.newFixedThreadPool(2)) {
      List<Future<Integer>> work = new ArrayList<>();
      for (String token : List.of(patient, other))
        work.add(
            pool.submit(
                () -> {
                  barrier.await(10, TimeUnit.SECONDS);
                  return mvc.perform(
                          post("/api/appointments/multi-book")
                              .header("Authorization", "Bearer " + token)
                              .contentType("application/json")
                              .content(body))
                      .andReturn()
                      .getResponse()
                      .getStatus();
                }));
      assertEquals(
          Set.of(200, 409),
          Set.of(
              work.getFirst().get(20, TimeUnit.SECONDS), work.getLast().get(20, TimeUnit.SECONDS)));
      assertEquals(
          1,
          db.queryForObject(
              "select count(distinct patient_id) from appointments where slot_id in (?,?)",
              Integer.class,
              a,
              b));
    }
  }

  @Test
  void passesAndWaits() throws Exception {
    long a = slot(1, 25), id = book(a);
    String path = "appointments/" + id + "/pass", body = "{\"labId\":1,\"slotId\":" + a + "}";
    call(404, "GET", path, patient, null);
    call(200, "POST", "alerts/slot-waitlist", other, body);
    call(409, "POST", "alerts/slot-waitlist", other, body);
    status(id, "CONFIRMED");
    var pass = call(200, "GET", path, patient, null);
    call(404, "GET", path, other, null);
    long second = book(slot(1, 26));
    status(second, "CONFIRMED");
    assertNotEquals(
        pass.get("passCode"),
        call(200, "GET", "appointments/" + second + "/pass", admin, null).get("passCode"));
    String payload = "{\"qrPayload\":" + pass.get("qrPayload") + "}";
    call(200, "POST", "admin/passes/verify", admin, payload);
    status(id, "CANCELLED");
    call(404, "POST", "admin/passes/verify", admin, payload);
    call(404, "GET", path, patient, null);
    assertTrue(
        call(200, "GET", "notifications/my", other, null).toString().contains("SLOT_AVAILABLE"));
  }

  @Test
  void alerts() throws Exception {
    String w = "{\"labId\":1,\"diagnosticTestId\":2,\"targetPrice\":150}";
    call(200, "POST", "alerts/price-watch", patient, w);
    call(409, "POST", "alerts/price-watch", patient, w);
    for (int price : List.of(200, 120, 100)) {
      call(200, "PATCH", "admin/tests/2/price", admin, "{\"price\":" + price + "}");
      assertEquals(
          price == 200 ? 0 : 1,
          db.queryForObject(
              "select count(*) from notifications where type='PRICE_DROP'", Integer.class));
    }
    long id = db.queryForObject("select id from notifications where type='PRICE_DROP'", Long.class);
    String path = "notifications/" + id + "/read";
    call(404, "PATCH", path, other, null);
    call(204, "PATCH", path, patient, null);
    call(204, "PATCH", path, patient, null);
    assertTrue(
        call(200, "GET", "notifications/my", patient, null).toString().contains("\"isRead\":true"));
  }

  @Test
  void reviews() throws Exception {
    long id = book(slot(1, 27));
    String r = "{\"appointmentId\":" + id + ",\"rating\":4,\"comment\":\"Helpful\"}",
        path = "labs/1/reviews";
    call(401, "POST", path, null, r);
    call(404, "POST", path, patient, r);
    status(id, "CONFIRMED");
    status(id, "COMPLETED");
    call(404, "POST", path, other, r);
    call(400, "POST", path, patient, r.replace(":4,", ":6,"));
    call(200, "POST", path, patient, r);
    call(409, "POST", path, patient, r);
    var feed = call(200, "GET", path + "?sort=highest", null, null);
    assertEquals(4, feed.get("averageRating").asInt());
    assertFalse(feed.toString().contains("appointmentId"));
  }

  @Test
  void dashboard() throws Exception {
    for (String token : List.of(admin, patient)) call(403, "GET", "admin/users", token, null);
    var users = call(200, "GET", "admin/users?role=PATIENT", root, null);
    assertFalse(users.toString().toLowerCase().contains("password"));
    assertEquals(2, users.size());
    call(200, "GET", "admin/labs", root, null);
    call(200, "PATCH", "admin/labs/10/verification", root, "{\"verified\":false}");
    var report = call(200, "GET", "admin/analytics?from=2020-01-01", root, null);
    assertEquals(9, report.get("verifiedLabs").asInt());
    assertTrue(report.get("totalEstimatedSavings").isNull());
  }

  @Test
  void publicData() throws Exception {
    assertEquals(10, call(200, "GET", "labs", null, null).size());
    assertEquals(
        1,
        call(200, "GET", "labs?pincode=600045&wheelchairAccessible=true&hasLift=true", null, null)
            .size());
    call(400, "GET", "labs?pincode=012345", null, null);
    assertEquals(5, call(200, "GET", "schemes", null, null).size());
    assertEquals(1, call(200, "GET", "labs/subsidised?pincode=600045", null, null).size());
    assertEquals("CBC", call(200, "GET", "tests/1/explain", null, null).get("shortName").asText());
    call(400, "POST", "sponsorships", patient, "{\"amount\":0}");
    call(200, "POST", "sponsorships", patient, "{\"amount\":500,\"anonymous\":true}");
    var impact = call(200, "GET", "sponsorships/impact", null, null);
    assertEquals(2000, impact.get("totalSimulatedContributions").asInt());
    assertFalse(impact.toString().contains("email"));
  }

  @Test
  void search() throws Exception {
    for (String query :
        List.of(
            "CBC under 500 near Tambaram",
            "Tambaram la CBC test 500 kulla venum",
            "CBC ₹500 600045",
            "சிபிசி தாம்பரத்தில் 500 ரூபாய்க்குள்")) {
      var r = call(200, "POST", "search/natural", null, "{\"query\":\"" + query + "\"}");
      assertEquals("600045", r.at("/parsedIntent/pincode").asText(), query);
      assertEquals(500, r.at("/parsedIntent/maxBudget").asInt(), query);
      assertTrue(r.get("results").size() > 0, query);
    }
    var result =
        call(
            200,
            "POST",
            "search/natural",
            null,
            "{\"query\":\"Blood sugar below 500 with home collection\"}");
    assertTrue(result.get("requiresClarification").asBoolean());
    assertTrue(result.at("/parsedIntent/homeCollectionPreferred").asBoolean());
  }

  @Test
  void quote() throws Exception {
    String path = "compare/hospital-estimate";
    var r =
        call(
            200,
            "POST",
            path,
            patient,
            "{\"quotedTotal\":10,\"diagnosticTestIds\":[1],\"estimatedTravelCostPerLab\":100}");
    assertEquals(100, r.get("travelCost").asInt());
    assertEquals(10 - r.get("optimisedTotal").asInt(), r.get("savingsAmount").asInt());
    assertTrue(r.get("savingsAmount").asInt() < 0);
    assertEquals(r.get("savingsAmount").asInt() * 10, r.get("savingsPercentage").asInt());
    for (String text : List.of("CBC unknown", "thyroid"))
      assertFalse(
          call(
                  200,
                  "POST",
                  path,
                  patient,
                  "{\"quotedTotal\":100,\"extractedText\":\"" + text + "\"}")
              .has("savingsAmount"));
    call(400, "POST", path, patient, "{\"quotedTotal\":0}");
    var pkg =
        call(
            200,
            "POST",
            path,
            patient,
            "{\"quotedTotal\":10000,\"diagnosticTestIds\":[2,5,19],\"maxLabVisits\":1}");
    assertEquals(pkg.get("optimisedTotal"), pkg.get("optimisedTestCost"));
  }

  JsonNode upload(int expected, String type, byte[] data) throws Exception {
    var res =
        mvc.perform(
                multipart("/api/prescriptions/extract")
                    .file(
                        new org.springframework.mock.web.MockMultipartFile(
                            "file", "doc", type, data))
                    .header("Authorization", "Bearer " + patient))
            .andReturn()
            .getResponse();
    assertEquals(expected, res.getStatus());
    return json.readTree(res.getContentAsByteArray());
  }

  @Test
  void scanner() throws Exception {
    var bytes = new java.io.ByteArrayOutputStream();
    try (var doc = new org.apache.pdfbox.pdmodel.PDDocument()) {
      var page = new org.apache.pdfbox.pdmodel.PDPage();
      doc.addPage(page);
      try (var stream = new org.apache.pdfbox.pdmodel.PDPageContentStream(doc, page)) {
        stream.beginText();
        stream.newLineAtOffset(30, 500);
        stream.setFont(
            new org.apache.pdfbox.pdmodel.font.PDType1Font(
                org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA),
            12);
        stream.showText("CBC CBC LFT thyroid PrivateName");
        stream.endText();
      }
      doc.save(bytes);
    }
    var result = upload(200, "application/pdf", bytes.toByteArray());
    assertEquals(2, result.get("matchedTests").size());
    assertFalse(result.toString().contains("PrivateName"));
    assertEquals(1, result.get("ambiguousMatches").size());
    String body =
        "{\"prescriptionId\":" + result.get("prescriptionId") + ",\"diagnosticTestIds\":[1,4]}";
    call(404, "POST", "prescriptions/confirm", other, body);
    call(400, "POST", "prescriptions/confirm", patient, body.replace("[1,4]", "[1,1]"));
    call(200, "POST", "prescriptions/confirm", patient, body);
    assertTrue(
        call(200, "GET", "prescriptions/my", patient, null)
            .findValues("prescriptionId")
            .contains(result.get("prescriptionId")));
    assertEquals(0, call(200, "GET", "prescriptions/my", other, null).size());
  }

  @Test
  void images() throws Exception {
    var bytes = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(3, 3, 1), "png", bytes);
    assertEquals(
        "MANUAL", upload(200, "image/png", bytes.toByteArray()).get("extractionMethod").asText());
    upload(415, "image/jpeg", bytes.toByteArray());
    upload(415, "text/plain", new byte[] {1});
    upload(400, "image/png", new byte[0]);
    upload(413, "image/png", new byte[5242881]);
  }

  @Test
  void security() throws Exception {
    call(401, "GET", "prescriptions/my", null, null);
    var res =
        mvc.perform(
                options("/api/labs")
                    .header("Origin", "http://localhost:5173")
                    .header("Access-Control-Request-Method", "GET"))
            .andReturn()
            .getResponse();
    assertEquals(200, res.getStatus());
    for (int i = 0; i < 5; i++)
      mvc.perform(
          post("/api/auth/register")
              .with(
                  q -> {
                    q.setRemoteAddr("192.0.2.1");
                    return q;
                  })
              .contentType("application/json")
              .content("{}"));
    var denied =
        mvc.perform(
                post("/api/auth/register")
                    .with(
                        q -> {
                          q.setRemoteAddr("192.0.2.1");
                          return q;
                        })
                    .contentType("application/json")
                    .content("{}"))
            .andReturn()
            .getResponse();
    assertEquals(429, denied.getStatus());
    assertNotNull(denied.getHeader("Retry-After"));
    assertEquals(
        200, mvc.perform(get("/swagger-ui/index.html")).andReturn().getResponse().getStatus());
  }
}
