package com.carecompare.service;

import static org.springframework.http.HttpStatus.*;

import com.carecompare.dto.P2.*;
import com.carecompare.repository.Records;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class Prescriptions {
  private final Records db;
  private final DiagnosticTestMatchingService matching;

  public Prescriptions(Records db, DiagnosticTestMatchingService matching) {
    this.db = db;
    this.matching = matching;
  }

  @Transactional
  public Object save(long user, PrescriptionExtractionService.Extraction e) {
    var result = matching.match(e.text());
    long id =
        db.id(
            "insert into prescriptions(patient_id,extraction_status,extraction_method)"
                + " values(?,'PENDING_CONFIRMATION',?) returning id",
            user,
            e.method());
    for (var m : result.matchedTests())
      db.update(
          "insert into"
              + " prescription_tests(prescription_id,diagnostic_test_id,matched_text,match_status,confidence_score)"
              + " values(?,?,?,'MATCHED',?)",
          id,
          m.testId(),
          m.matchedText(),
          m.confidence());
    return Map.of(
        "prescriptionId",
        id,
        "status",
        "PENDING_CONFIRMATION",
        "extractionMethod",
        e.method(),
        "matchedTests",
        result.matchedTests(),
        "ambiguousMatches",
        result.ambiguousMatches(),
        "unmatchedTerms",
        result.unmatchedTerms(),
        "requiresConfirmation",
        true);
  }

  @Transactional
  public Object confirm(long user, Confirmation c) {
    long id = c.prescriptionId();
    var p =
        db.one(
            "select extraction_status from prescriptions where id=? and patient_id=? for update",
            id,
            user);
    if ("CONFIRMED".equals(p.get("extractionStatus"))) throw new ResponseStatusException(CONFLICT);
    if (new HashSet<>(c.diagnosticTestIds()).size() != c.diagnosticTestIds().size())
      throw new ResponseStatusException(BAD_REQUEST);
    for (long test : c.diagnosticTestIds()) {
      if (db.update(
              """
              insert into prescription_tests(prescription_id,diagnostic_test_id,match_status,confirmed)
              select ?,id,'MANUAL',true from diagnostic_tests where id=?
              on conflict(prescription_id,diagnostic_test_id) do update set confirmed=true
              """,
              id,
              test)
          == 0) throw new ResponseStatusException(BAD_REQUEST, "Unknown test");
    }
    db.required(
        "update prescriptions set extraction_status='CONFIRMED',confirmed_at=now() where id=? and"
            + " patient_id=?",
        id,
        user);
    return Map.of(
        "prescriptionId", id, "status", "CONFIRMED", "diagnosticTestIds", c.diagnosticTestIds());
  }

  public Object history(long user, int page, int size) {
    return db.rows(
        """
        select id prescription_id,extraction_status status,extraction_method,created_at,confirmed_at,
        array(select diagnostic_test_id from prescription_tests where prescription_id=p.id and confirmed order by diagnostic_test_id) diagnostic_test_ids,
        array(select diagnostic_test_id from prescription_tests where prescription_id=p.id and match_status='MATCHED') matched_test_ids
        from prescriptions p where patient_id=? order by id desc limit ? offset ?
        """,
        user,
        size,
        (long) page * size);
  }
}
