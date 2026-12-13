package com.blog.interfaces.rest.auth;

import com.blog.application.auth.AuthApplicationService;
import com.blog.application.auth.AuthViews.LoginResult;
import com.blog.application.auth.AuthViews.ProfileView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.blog.interfaces.rest.support.InMemoryRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "认证", description = "管理员登录")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthApplicationService authService;
    private final TokenIssuer tokenIssuer;
    private final InMemoryRateLimiter rateLimiter;

    public AuthController(AuthApplicationService authService, TokenIssuer tokenIssuer,
                          InMemoryRateLimiter rateLimiter) {
        this.authService = authService;
        this.tokenIssuer = tokenIssuer;
        this.rateLimiter = rateLimiter;
    }

    @Operation(summary = "登录", description = "校验凭证并签发 Sa-Token")
    @PostMapping("/login")
    public LoginResult login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        var profile = authService.authenticate(request.username(), request.password());
        if (profile.isEmpty()) {
            rateLimiter.consume("login:" + servletRequest.getRemoteAddr(), 10, java.time.Duration.ofMinutes(15));
            throw new com.blog.domain.common.DomainException("UNAUTHORIZED", "用户名或密码不正确");
        }
        return tokenIssuer.issue(profile.get());
    }
}

record LoginRequest(
        @NotBlank(message = "用户名不能为空") String username,
        @NotBlank(message = "密码不能为空") @Size(min = 1, max = 64, message = "密码长度不合法") String password) {
}
