package com.carecompare.repository;

import static org.springframework.http.HttpStatus.*;

import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

@Repository
public class Records {
  private final JdbcClient jdbc;

  public Records(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public List<Map<String, Object>> rows(String sql, Object... args) {
    return jdbc.sql(sql)
        .params(args)
        .query(
            (rs, n) -> {
              Map<String, Object> result = new LinkedHashMap<>();
              var meta = rs.getMetaData();
              for (int i = 1; i <= meta.getColumnCount(); i++) {
                String key =
                    java.util.regex.Pattern.compile("_([a-z])")
                        .matcher(meta.getColumnLabel(i))
                        .replaceAll(m -> m.group(1).toUpperCase(Locale.ROOT));
                Object v = rs.getObject(i);
                if (v instanceof java.sql.Array array) v = array.getArray();
                if (v instanceof java.sql.Timestamp t) v = t.toInstant();
                result.put(key, v);
              }
              return result;
            })
        .list();
  }

  public Map<String, Object> one(String sql, Object... args) {
    return rows(sql, args).stream()
        .findFirst()
        .orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
  }

  public int update(String sql, Object... args) {
    return jdbc.sql(sql).params(args).update();
  }

  public void required(String sql, Object... args) {
    if (update(sql, args) == 0) throw new ResponseStatusException(NOT_FOUND);
  }

  public long id(String sql, Object... args) {
    return jdbc.sql(sql)
        .params(args)
        .query(Long.class)
        .optional()
        .orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
  }
}
