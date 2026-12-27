package io.github.himanshu34562.study.common;

import java.io.IOException;
import java.net.URI;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/**
 * Who may call what. Spring Security runs as servlet filters before Spring MVC, so a blocked
 * request never reaches a controller. Public: @WebMvcTest tests in every module @Import it.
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
                // Unauthenticated request on a locked path: answer 401 in our problem+json format.
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) ->
                                writeUnauthorized(json, request, response)));
        return http.build();
    }

    // Filters run before Spring MVC, so @RestControllerAdvice can't help here: write the
    // response by hand. WWW-Authenticate: Bearer (RFC 6750) says "send a bearer token";
    // Boot's default "Basic" would make browsers pop up a password dialog.
    private static void writeUnauthorized(JsonMapper json, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED, "Sign in to use this endpoint.");
        problem.setInstance(URI.create(request.getRequestURI()));

        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), problem);
    }
}
