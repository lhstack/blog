package com.blog.interfaces.rest.support;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InMemoryRateLimiterTest {
    @Test
    void countsLoginFailuresAndRateLimitedRequestsWithoutExposingIpKeys() {
        var limiter = new InMemoryRateLimiter();
        for (int attempt = 0; attempt < 10; attempt++) {
            limiter.consume("login:192.0.2.10", 10, Duration.ofMinutes(15));
        }
        assertThatThrownBy(() -> limiter.consume("login:192.0.2.10", 10, Duration.ofMinutes(15)))
                .isInstanceOf(BizException.class);
        var snapshot = limiter.snapshot();
        assertThat(snapshot.loginFailureAttempts()).isEqualTo(11);
        assertThat(snapshot.rateLimitedRequests()).isEqualTo(1);
        assertThat(snapshot.toString()).doesNotContain("192.0.2.10");
    }
}
