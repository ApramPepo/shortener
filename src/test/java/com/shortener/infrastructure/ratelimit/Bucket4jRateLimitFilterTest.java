package com.shortener.infrastructure.ratelimit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Bucket4jRateLimitFilterTest {

    @Test
    void authorizesMatchingTokenOutsideProduction() {
        assertTrue(Bucket4jRateLimitFilter.isLoadTestBypassAuthorized("secret", "secret", false));
    }

    @Test
    void rejectsMismatchedToken() {
        assertFalse(Bucket4jRateLimitFilter.isLoadTestBypassAuthorized("secret", "wrong", false));
    }

    @Test
    void rejectsTokenInProductionProfile() {
        assertFalse(Bucket4jRateLimitFilter.isLoadTestBypassAuthorized("secret", "secret", true));
    }

    @Test
    void rejectsMissingOrBlankTokens() {
        assertFalse(Bucket4jRateLimitFilter.isLoadTestBypassAuthorized("", "secret", false));
        assertFalse(Bucket4jRateLimitFilter.isLoadTestBypassAuthorized("secret", " ", false));
    }
}
