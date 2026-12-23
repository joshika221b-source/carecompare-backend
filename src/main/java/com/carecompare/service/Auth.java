package com.carecompare.service;

import static org.springframework.http.HttpStatus.*;

import com.carecompare.dto.P1.*;
import com.carecompare.repository.Accounts;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class Auth {
  private final Accounts accounts;
  private final BCryptPasswordEncoder passwords;
  private final JwtEncoder encoder;
  private final long ttl;
  private final String dummy;

  public Auth(
      Accounts accounts,
      BCryptPasswordEncoder passwords,
      JwtEncoder encoder,
      @Value("${JWT_EXPIRATION_MS:86400000}") long ttl) {
    this.accounts = accounts;
    this.passwords = passwords;
    this.encoder = encoder;
    this.ttl = ttl;
    if (ttl < 1000) throw new IllegalArgumentException("JWT lifetime must be at least one second");
    dummy = passwords.encode(java.util.UUID.randomUUID().toString());
  }

  private void check(String password) {
    if (password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
      throw new ResponseStatusException(BAD_REQUEST, "Password exceeds 72 bytes");
  }

  public Profile register(Register r) {
    check(r.password());
    return accounts.find(accounts.create(r, passwords.encode(r.password()))).orElseThrow();
  }

  public Token login(Login r) {
    check(r.password());
    var c = accounts.credentials(r.email());
    if (!passwords.matches(r.password(), c.map(Accounts.Credentials::passwordHash).orElse(dummy))
        || c.isEmpty()) throw new ResponseStatusException(UNAUTHORIZED, "Invalid credentials");
    var user = accounts.find(c.get().id()).orElseThrow();
    Instant now = Instant.now(),
        end = now.plusMillis(ttl).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
    var claims =
        JwtClaimsSet.builder()
            .issuer("carecompare")
            .subject("" + user.id())
            .issuedAt(now)
            .expiresAt(end)
            .build();
    return new Token(
        encoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue(),
        end,
        user);
  }
}
