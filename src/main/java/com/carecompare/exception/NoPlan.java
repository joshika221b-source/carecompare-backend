package com.carecompare.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class NoPlan extends ResponseStatusException {
  public NoPlan(String detail) {
    super(HttpStatus.UNPROCESSABLE_ENTITY, detail);
  }
}
