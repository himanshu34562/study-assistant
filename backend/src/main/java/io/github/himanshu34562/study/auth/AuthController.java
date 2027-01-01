package io.github.himanshu34562.study.auth;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

/** HTTP endpoints of the auth module. Thin: parse and validate, call the service, shape the answer. */
@RestController
@RequestMapping("/auth")  // prefix for every route in this class
class AuthController{

    private final SignupService signupService;
    private final LoginService loginService;

    AuthController(SignupService signupService, LoginService loginService) {
        this.signupService = signupService;
        this.loginService = loginService;
    }

    // POST /auth/signup. @RequestBody: JSON -> SignupRequest (Jackson). @Valid: rules checked
    // first; a failure becomes a 400 problem+json and this method never runs.
    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)  // 201: a new user was created
    SignupResponse signUp(@Valid @RequestBody SignupRequest request) {
        User user = signupService.signUp(request.email(), request.password());
        // Map to the response DTO: the User (with its hash) never leaves this method.
        // No Location header yet: there is no GET for a user until /me in 1g.
        return new SignupResponse(user.id(), user.email());
    }

    // POST /auth/login -> 200 with a bearer token. Wrong email or password -> InvalidCredentialsException
    // -> 401 (AuthExceptionHandler), the same answer for both.
    @PostMapping("/login")
    TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return TokenResponse.bearer(loginService.login(request.email(), request.password()));
    }
}
