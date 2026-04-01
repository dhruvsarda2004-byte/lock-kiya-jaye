package com.lockkiyajaye.security;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class OAuth2UserService extends DefaultOAuth2UserService {

    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional
    public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
        OAuth2User oAuth2User = super.loadUser(userRequest);
        Map<String, Object> attributes = oAuth2User.getAttributes();

        String email = (String) attributes.get("email");
        String name = (String) attributes.get("name");
        String sub = (String) attributes.get("sub");

        Long userId = syncUser(email, name, sub);

        return new AuthenticatedUser(
            userId,
            email,
            name,
            attributes,
            oAuth2User.getAuthorities()
        );
    }

    private Long syncUser(String email, String name, String sub) {
        Long existingUserId = jdbcTemplate.query(
            "SELECT id FROM users WHERE email = ?",
            rs -> rs.next() ? rs.getLong("id") : null,
            email
        );

        if (existingUserId == null) {
            log.info("Creating new user for email: {}", email);
            jdbcTemplate.update(
                "INSERT INTO users (email, name, google_sub, membership_tier, created_at) VALUES (?, ?, ?, 'NORMAL', ?)",
                email, name, sub, new Timestamp(System.currentTimeMillis())
            );
            return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        } else {
            log.info("Updating existing user name for email: {}", email);
            jdbcTemplate.update("UPDATE users SET name = ? WHERE id = ?", name, existingUserId);
            return existingUserId;
        }
    }
}
