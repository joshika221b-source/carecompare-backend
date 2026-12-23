package com.carecompare.repository;

import com.carecompare.dto.P1.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class Accounts {
  private final JdbcClient db;

  private final boolean demo;

  public Accounts(JdbcClient db, org.springframework.core.env.Environment env) {
    demo = env.matchesProfiles("demo") && !env.matchesProfiles("prod", "production");
    this.db = db;
  }

  public Optional<Profile> find(long id) {
    return db.sql(
            "select id,full_name,email,phone,role,lab_id from users where id=? and enabled and (not"
                + " demo or ?)")
        .params(id, demo)
        .query(Profile.class)
        .optional();
  }

  public record Credentials(long id, String passwordHash) {}

  public Optional<Credentials> credentials(String email) {
    return db.sql(
            "select id,password_hash from users where email=lower(?) and enabled and (not demo or"
                + " ?)")
        .params(email, demo)
        .query(Credentials.class)
        .optional();
  }

  public long create(Register r, String hash) {
    return db.sql(
            "insert into users(full_name,email,phone,password_hash,role) values"
                + " (?,lower(?),?,?,'PATIENT') returning id")
        .params(r.fullName().strip(), r.email(), r.phone(), hash)
        .query(Long.class)
        .single();
  }
}
