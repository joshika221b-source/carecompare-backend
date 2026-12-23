package com.carecompare.config;

import static org.springframework.http.HttpMethod.*;

import com.carecompare.repository.Accounts;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import java.time.*;
import java.util.*;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.authentication.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.servlet.config.annotation.*;

@org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
@Configuration
@SecurityScheme(
    name = "bearer",
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "JWT")
public class WebConfig implements WebMvcConfigurer {
  @Value("${ALLOWED_ORIGINS:${CORS_ALLOWED_ORIGINS:http://localhost:3000,http://localhost:5173}}")
  String[] origins;

  private final Limits limits;

  public WebConfig(Limits limits) {
    this.limits = limits;
  }

  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(limits);
  }

  public void addCorsMappings(CorsRegistry registry) {
    registry
        .addMapping("/**")
        .allowedOrigins(origins)
        .allowedHeaders("Authorization", "Content-Type", "X-Lab-Id", "Idempotency-Key")
        .exposedHeaders("Retry-After")
        .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS");
  }

  @Bean
  BCryptPasswordEncoder passwords() {
    return new BCryptPasswordEncoder(12);
  }

  @Bean
  SecretKey key(@Value("${JWT_SECRET}") String secret) {
    byte[] bytes = secret.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    if (secret.isBlank() || bytes.length < 32)
      throw new IllegalArgumentException("JWT_SECRET requires at least 32 bytes");
    return new SecretKeySpec(bytes, "HmacSHA256");
  }

  @Bean
  JwtEncoder encoder(SecretKey key) {
    return new NimbusJwtEncoder(new ImmutableSecret<>(key));
  }

  @Bean
  JwtDecoder decoder(SecretKey key) {
    var decoder = NimbusJwtDecoder.withSecretKey(key).build();
    decoder.setJwtValidator(
        new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(
            new JwtTimestampValidator(Duration.ZERO),
            new JwtIssuerValidator("carecompare"),
            new JwtClaimValidator<Instant>("exp", Objects::nonNull),
            new JwtClaimValidator<String>("sub", s -> s != null && s.matches("[0-9]{1,18}"))));
    return decoder;
  }

  private void error(jakarta.servlet.http.HttpServletResponse response, int code)
      throws java.io.IOException {
    response.setStatus(code);
    response.setContentType("application/problem+json");
    response
        .getWriter()
        .print(
            "{\"status\":"
                + code
                + ",\"title\":\""
                + (code == 401 ? "Unauthorized" : "Forbidden")
                + "\"}");
  }

  @Bean
  SecurityFilterChain chain(HttpSecurity http, Accounts accounts) throws Exception {
    org.springframework.security.web.AuthenticationEntryPoint unauthorized =
        (r, s, e) -> error(s, 401);
    return http.csrf(c -> c.disable())
        .cors(c -> {})
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint(unauthorized)
                    .accessDeniedHandler((r, s, x) -> error(s, 403)))
        .authorizeHttpRequests(
            a ->
                a.dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR)
                    .permitAll()
                    .requestMatchers(
                        GET,
                        "/api/health",
                        "/api/labs/{id}/reviews",
                        "/api/tests/{id}/explain",
                        "/api/labs/subsidised",
                        "/api/schemes",
                        "/api/sponsorships/impact",
                        "/api/tests",
                        "/api/tests/search",
                        "/api/tests/{id:[0-9]+}",
                        "/api/labs",
                        "/api/labs/{id:[0-9]+}",
                        "/api/labs/{id}/tests",
                        "/api/labs/{id}/packages",
                        "/api/labs/{id}/slots",
                        "/swagger-ui.html",
                        "/swagger-ui/**",
                        "/v3/api-docs/**",
                        "/v3/api-docs.yaml")
                    .permitAll()
                    .requestMatchers(
                        POST,
                        "/api/search/natural",
                        "/api/compare",
                        "/api/optimize",
                        "/api/auth/register",
                        "/api/auth/login")
                    .permitAll()
                    .requestMatchers(GET, "/api/auth/me")
                    .authenticated()
                    .requestMatchers(
                        "/api/admin/users",
                        "/api/admin/labs",
                        "/api/admin/labs/**",
                        "/api/admin/analytics")
                    .hasRole("SUPER_ADMIN")
                    .requestMatchers(GET, "/api/appointments/{id}/pass")
                    .authenticated()
                    .requestMatchers("/api/notifications/**", "/api/sponsorships")
                    .authenticated()
                    .requestMatchers(
                        POST, "/api/labs/{id}/reviews", "/api/compare/hospital-estimate")
                    .hasRole("PATIENT")
                    .requestMatchers("/api/prescriptions/**", "/api/alerts/**")
                    .hasRole("PATIENT")
                    .requestMatchers("/api/admin/**")
                    .hasAnyRole("LAB_ADMIN", "SUPER_ADMIN")
                    .requestMatchers("/api/appointments", "/api/appointments/**")
                    .hasRole("PATIENT")
                    .anyRequest()
                    .denyAll())
        .oauth2ResourceServer(
            o ->
                o.authenticationEntryPoint(unauthorized)
                    .accessDeniedHandler((r, s, x) -> error(s, 403))
                    .jwt(
                        j ->
                            j.jwtAuthenticationConverter(
                                jwt -> {
                                  var user =
                                      accounts
                                          .find(Long.parseLong(jwt.getSubject()))
                                          .orElseThrow(
                                              () -> new BadCredentialsException("Unknown account"));
                                  return UsernamePasswordAuthenticationToken.authenticated(
                                      user,
                                      null,
                                      List.of(new SimpleGrantedAuthority("ROLE_" + user.role())));
                                })))
        .build();
  }
}
