package com.lockkiyajaye;

import com.lockkiyajaye.security.JwtService;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Base class for integration tests providing security utility methods.
 */
public abstract class TestBase {

    @Autowired
    protected JwtService jwtService;

    /**
     * Generates a valid test JWT token for the given user ID.
     */
    protected String getTestJwt(Long userId) {
        return jwtService.generateToken(userId, "test@example.com", "Test User");
    }
}
