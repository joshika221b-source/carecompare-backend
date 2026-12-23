package com.carecompare.exception;

import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.*;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class Errors {
  @ExceptionHandler(Exception.class)
  ProblemDetail error(Exception e) {
    if (e instanceof ResponseStatusException r) return r.getBody();
    if (e instanceof MaxUploadSizeExceededException)
      return ProblemDetail.forStatus(HttpStatus.PAYLOAD_TOO_LARGE);
    if (e instanceof org.springframework.web.ErrorResponse r)
      return ProblemDetail.forStatus(r.getStatusCode());
    HttpStatus status =
        switch (e) {
          case DuplicateKeyException duplicate -> HttpStatus.CONFLICT;
          case PessimisticLockingFailureException lock -> HttpStatus.CONFLICT;
          case DataIntegrityViolationException invalid -> HttpStatus.BAD_REQUEST;
          case MultipartException malformed -> HttpStatus.BAD_REQUEST;
          case org.springframework.http.converter.HttpMessageNotReadableException malformed ->
              HttpStatus.BAD_REQUEST;
          case org.springframework.beans.TypeMismatchException bad -> HttpStatus.BAD_REQUEST;
          case AccessDeniedException denied -> HttpStatus.FORBIDDEN;
          case DataAccessResourceFailureException unavailable -> HttpStatus.SERVICE_UNAVAILABLE;
          default -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
    return ProblemDetail.forStatus(status);
  }
}
