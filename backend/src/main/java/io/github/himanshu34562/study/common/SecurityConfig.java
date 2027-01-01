package io.github.himanshu34562.study.common;

import java.io.IOException;
import java.net.URI;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.web.SecurityFilterChain;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/**
 * Who may call what. Spring Security runs as servlet filters before Spring MVC, so a blocked
 * request never reaches a controller. Public: @WebMvcTest tests in every module @Import it
 * (together with JwtConfig, which provides the JwtDecoder the resource server needs).
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    // Our chain replaces Spring Boot's default one (which locks everything, even /health).
    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, JsonMapper json) throws Exception {
        http
                // CSRF rides on cookies a browser attaches by itself. We send tokens in a header,
                // never a cookie, so there is nothing to forge. (Cookie tokens would need it back.)
                .csrf(AbstractHttpConfigurer::disable)
                // No server session, no JSESSIONID cookie: every request proves who it is.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // First matching rule wins; anyRequest() must be last.
                .authorizeHttpRequests(requests -> requests
                        // /error: where Boot forwards crashes; locked, a 500 would look like a 401.
                        .requestMatchers("/health", "/auth/**", "/error").permitAll()
                        .anyRequest().authenticated())
                // Resource server: read "Authorization: Bearer <jwt>", check it with the JwtDecoder
                // bean (JwtConfig: signature, HS256 only, expiry, issuer). Valid -> the request is
                // authenticated and the Jwt becomes the principal (sub = user id). Invalid -> 401.
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(Customizer.withDefaults())
                        .authenticationEntryPoint((request, response, exception) ->
                                writeUnauthorized(json, request, response, exception)))
                // No token at all on a locked path: same 401 format.
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) ->
                                writeUnauthorized(json, request, response, exception)));
        return http.build();
    }

    // Filters run before Spring MVC, so @RestControllerAdvice can't help here: write the
    // response by hand. WWW-Authenticate (RFC 6750): plain "Bearer" = "send a bearer token";
    // error="invalid_token" = "the one you sent is bad or expired, log in again". Boot's default
    // "Basic" would make browsers pop up a password dialog. The detail never says *why* a token
    // failed (bad signature vs expired): the client's next step is the same, and less is leaked.
    private static void writeUnauthorized(JsonMapper json, HttpServletRequest request,
            HttpServletResponse response, AuthenticationException exception) throws IOException {
        boolean badToken = exception instanceof InvalidBearerTokenException;
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED,
                badToken ? "The access token is invalid or has expired." : "Sign in to use this endpoint.");
        problem.setInstance(URI.create(request.getRequestURI()));

        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, badToken ? "Bearer error=\"invalid_token\"" : "Bearer");
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), problem);
    }
}
