package com.example.boogle.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;

class BasicAuthTest {

    private static String header(String userAndPass) {
        return "Basic " + Base64.getEncoder().encodeToString(userAndPass.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void noPasswordMeansOpen() {
        assertTrue(BasicAuth.accepts(null, ""));
        assertTrue(BasicAuth.accepts(null, null));
    }

    @Test
    void rightPasswordWithAnyUserName() {
        assertTrue(BasicAuth.accepts(header("boogle:領養123"), "領養123"));
        assertTrue(BasicAuth.accepts(header(":領養123"), "領養123"));
    }

    @Test
    void wrongOrMissingPasswordIsRejected() {
        assertFalse(BasicAuth.accepts(null, "pw"));
        assertFalse(BasicAuth.accepts(header("boogle:wrong"), "pw"));
        assertFalse(BasicAuth.accepts("Basic !!!not-base64", "pw"));
        assertFalse(BasicAuth.accepts("Bearer pw", "pw"));
        assertFalse(BasicAuth.accepts(header("no-colon"), "pw"));
    }
}
