package com.carecompare.config;

import com.carecompare.dto.P1.Profile;
import jakarta.servlet.http.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class Limits implements HandlerInterceptor {
  @Value("${LOGIN_LIMIT:10}")
  int login;

  @Value("${REGISTER_LIMIT:5}")
  int register;

  @Value("${EXTRACT_LIMIT:5}")
  int extract;

  @Value("${PROFILE_LIMIT:60}")
  int profile;

  private final Map<String, Deque<Long>> windows = new HashMap<>();

  private synchronized int retry(String key, int max, long now) {
    if (!windows.containsKey(key) && windows.size() >= 10000) {
      windows.values().removeIf(q -> q.isEmpty() || q.getLast() <= now - 60000);
      if (windows.size() >= 10000) return 60;
    }
    var q = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
    while (!q.isEmpty() && q.getFirst() <= now - 60000) q.removeFirst();
    if (q.size() >= Math.max(max, 1)) return (int) Math.max(1, (q.getFirst() + 60999 - now) / 1000);
    q.addLast(now);
    return 0;
  }

  public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler)
      throws Exception {
    if (!(handler instanceof org.springframework.web.method.HandlerMethod method)
        || "OPTIONS".equals(req.getMethod())) return true;
    String name = method.getMethod().getName();
    int limit =
        switch (name) {
          case "login" -> login;
          case "register" -> register;
          case "extract" -> extract;
          case "me" -> profile;
          default -> -1;
        };
    if (limit == -1) return true;
    String client = req.getRemoteAddr();
    if (name.equals("extract") || name.equals("me")) {
      var auth = SecurityContextHolder.getContext().getAuthentication();
      if (auth != null && auth.getPrincipal() instanceof Profile p) client = "user" + p.id();
    }
    int wait = retry(name + ":" + client, limit, System.currentTimeMillis());
    if (wait == 0) return true;
    res.setStatus(429);
    res.setHeader("Retry-After", "" + wait);
    res.setContentType("application/problem+json");
    res.getWriter().write("{\"status\":429,\"title\":\"Too Many Requests\"}");
    return false;
  }
}
