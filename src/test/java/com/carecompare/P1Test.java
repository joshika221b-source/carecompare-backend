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
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class P1Test {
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

  @Test
  void upgrade() {
    var f =
        Flyway.configure().dataSource(url, "postgres", "").schemas("upgrade").target("2").load();
    f.migrate();
    var next = Flyway.configure().dataSource(url, "postgres", "").schemas("upgrade").load();
    assertEquals(1, next.migrate().migrationsExecuted);
    assertEquals(0, db.queryForObject("select count(*) from upgrade.users", Integer.class));
  }

  @Test
  void publicRoutes() throws Exception {
    for (String path :
        List.of(
            "health",
            "tests",
            "tests/search?query=CBC",
            "tests/1",
            "labs",
            "labs/1",
            "labs/1/tests",
            "labs/1/packages",
            "labs/1/slots")) call(200, "GET", path, null, null);
    for (String path : List.of("compare", "optimize"))
      call(200, "POST", path, null, "{\"diagnosticTestIds\":[1]}");
    assertEquals(200, mvc.perform(get("/v3/api-docs")).andReturn().getResponse().getStatus());
  }

  @Test
  void auth() throws Exception {
    String register =
        """
        {"email":"Other@carecompare.com","password":"DemoCare!42","fullName":"Other","phone":"9000000000","role":"SUPER_ADMIN"}
        """;
    assertEquals(
        "PATIENT", call(201, "POST", "auth/register", null, register).get("role").asText());
    call(409, "POST", "auth/register", null, register.replace("Other", "other"));
    call(
        401,
        "POST",
        "auth/login",
        null,
        "{\"email\":\"patient@carecompare.com\",\"password\":\"wrong\"}");
    call(401, "GET", "auth/me", null, null);
    call(401, "GET", "auth/me", "invalid", null);
    var expired =
        encoder
            .encode(
                JwtEncoderParameters.from(
                    JwsHeader.with(MacAlgorithm.HS256).build(),
                    JwtClaimsSet.builder()
                        .subject("1")
                        .issuer("carecompare")
                        .issuedAt(Instant.now().minusSeconds(20))
                        .expiresAt(Instant.now().minusSeconds(5))
                        .build()))
            .getTokenValue();
    call(401, "GET", "auth/me", expired, null);
    String patient = login("patient");
    assertFalse(call(200, "GET", "auth/me", patient, null).has("passwordHash"));
    call(403, "GET", "admin/tests", patient, null);
    String superuser = login("superadmin");
    call(400, "GET", "admin/tests", superuser, null);
    assertEquals(
        200,
        mvc.perform(
                get("/api/admin/tests")
                    .header("Authorization", "Bearer " + superuser)
                    .header("X-Lab-Id", 2))
            .andReturn()
            .getResponse()
            .getStatus());
  }

  long slot(int days) {
    return db.queryForObject(
        "insert into appointment_slots(lab_id,start_time,end_time) values(1,now()+?*interval '1"
            + " day',now()+?*interval '1 day'+interval '30 minutes') returning id",
        Long.class,
        days,
        days);
  }

  String book(long slot) {
    return "{\"slotId\":" + slot + ",\"testIds\":[3],\"totalAmount\":1}";
  }

  @Test
  void race() throws Exception {
    String body = book(slot(40));
    String reg =
        """
        {"email":"second@carecompare.com","password":"DemoCare!42","fullName":"Second","phone":"9000000000"}
        """;
    call(201, "POST", "auth/register", null, reg);
    var barrier = new CyclicBarrier(2);
    try (var pool = Executors.newFixedThreadPool(2)) {
      List<Future<Integer>> results = new ArrayList<>();
      for (String token : List.of(login("second"), login("patient")))
        results.add(
            pool.submit(
                () -> {
                  barrier.await(10, TimeUnit.SECONDS);
                  return mvc.perform(
                          post("/api/appointments")
                              .header("Authorization", "Bearer " + token)
                              .contentType("application/json")
                              .content(body))
                      .andReturn()
                      .getResponse()
                      .getStatus();
                }));
      int a = results.getFirst().get(20, TimeUnit.SECONDS),
          b = results.getLast().get(20, TimeUnit.SECONDS);
      assertEquals(List.of(201, 409), java.util.stream.Stream.of(a, b).sorted().toList());
      assertEquals(
          1,
          db.queryForObject(
              "select count(*) from appointments where slot_id=? and status<>'CANCELLED'",
              Integer.class,
              json.readTree(body).get("slotId").asLong()));
      long id =
          db.queryForObject(
              "select id from appointments where slot_id=?",
              Long.class,
              json.readTree(body).get("slotId").asLong());
      call(
          404,
          "PATCH",
          "appointments/" + id + "/cancel",
          login(a == 201 ? "patient" : "second"),
          null);
    }
  }

  @Test
  void workflow() throws Exception {
    String patient = login("patient"), admin = login("labadmin");
    long slot = slot(30);
    call(409, "POST", "appointments", patient, book(slot(-3)));
    call(400, "POST", "appointments", patient, book(slot).replace("[3]", "[99999]"));
    long foreign = db.queryForObject("select id from packages where lab_id=2 limit 1", Long.class);
    call(
        400,
        "POST",
        "appointments",
        patient,
        "{\"slotId\":" + slot + ",\"packageIds\":[" + foreign + "]}");
    call(404, "DELETE", "admin/packages/" + foreign, admin, null);
    var first = call(201, "POST", "appointments", patient, book(slot));
    assertEquals(
        db.queryForObject(
            "select price from lab_tests where lab_id=1 and test_id=3", Integer.class),
        first.get("totalAmount").asInt());
    call(200, "PATCH", "admin/tests/3/price", admin, "{\"price\":12.5}");
    assertEquals(1, call(200, "GET", "admin/tests/3/price-history", admin, null).size());
    assertEquals(first, call(200, "GET", "admin/appointments/" + first.get("id"), admin, null));
    assertTrue(call(200, "GET", "appointments/my?status=PENDING", patient, null).size() > 0);
    call(409, "DELETE", "admin/slots/" + slot, admin, null);
    call(200, "PATCH", "appointments/" + first.get("id") + "/cancel", patient, null);
    var second = call(201, "POST", "appointments", patient, book(slot));
    assertEquals(12.5, second.get("totalAmount").asDouble());
    String path = "admin/appointments/" + second.get("id") + "/status";
    call(409, "PATCH", path, admin, "{\"status\":\"COMPLETED\"}");
    call(200, "PATCH", path, admin, "{\"status\":\"CONFIRMED\"}");
    call(200, "PATCH", path, admin, "{\"status\":\"COMPLETED\"}");
    call(409, "PATCH", "appointments/" + second.get("id") + "/cancel", patient, null);
  }

  @Test
  void manage() throws Exception {
    String admin = login("labadmin");
    String b = "{\"name\":\"Panel\",\"price\":900,\"hours\":6,\"testIds\":[2,4]}";
    String path =
        "admin/packages/" + call(201, "POST", "admin/packages", admin, b).get("packageId");
    call(200, "PUT", path, admin, b.replace("900", "700"));
    call(204, "DELETE", path, admin, null);
    long other =
        db.queryForObject("select id from appointment_slots where lab_id=2 limit 1", Long.class);
    call(404, "DELETE", "admin/slots/" + other, admin, null);
    Instant start = Instant.now().plusSeconds(9000000);
    String w = "{\"startTime\":\"" + start + "\",\"endTime\":\"" + start.plusSeconds(600) + "\"}";
    path = "admin/slots/" + call(201, "POST", "admin/slots", admin, w).get("id");
    call(409, "POST", "admin/slots", admin, w);
    call(200, "PUT", path, admin, w.replace(start.toString(), start.plusSeconds(60).toString()));
    call(204, "DELETE", path, admin, null);
  }

  @Test
  void pricePropagation() throws Exception {
    String admin = login("labadmin");
    call(400, "PATCH", "admin/tests/4/price", admin, "{\"price\":-1}");
    call(200, "PATCH", "admin/tests/4/price", admin, "{\"price\":1.25}");
    for (String route : List.of("compare", "optimize")) {
      var result = call(200, "POST", route, null, "{\"diagnosticTestIds\":[4]}");
      if (route.equals("compare")) result = result.get("recommended");
      assertEquals(1.25, result.at("/plan/total").asDouble());
    }
  }

  boolean available(long id) throws Exception {
    for (var slot : call(200, "GET", "labs/1/slots", null, null))
      if (slot.get("id").asLong() == id) return true;
    return false;
  }

  @Test
  void packageSnapshot() throws Exception {
    String admin = login("labadmin"), patient = login("patient");
    long slot = slot(80);
    assertTrue(available(slot));
    String body = "{\"name\":\"Snapshot\",\"price\":123,\"hours\":4,\"testIds\":[1,2]}";
    long id = call(201, "POST", "admin/packages", admin, body).get("packageId").asLong();
    String booking = "{\"slotId\":" + slot + ",\"packageIds\":[" + id + "]}";
    var saved = call(201, "POST", "appointments", patient, booking);
    assertFalse(available(slot));
    call(204, "DELETE", "admin/packages/" + id, admin, null);
    String path = "admin/appointments/" + saved.get("id");
    assertEquals(saved, call(200, "GET", path, admin, null));
    assertEquals(123, saved.at("/items/0/price").asInt());
    call(200, "PATCH", path + "/status", admin, "{\"status\":\"CANCELLED\"}");
    assertTrue(available(slot));
    call(400, "POST", "appointments", patient, booking);
  }
}
