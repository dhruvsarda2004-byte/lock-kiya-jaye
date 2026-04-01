package com.lockkiyajaye;

import com.lockkiyajaye.security.JwtAuthFilter;
import com.lockkiyajaye.security.JwtService;
import org.mockito.Mockito;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@TestConfiguration
public class TestSecurityConfig {

    @Bean
    @Primary
    public JwtService jwtService() {
        JwtService mock = Mockito.mock(JwtService.class);
        
        // Predicatable token generation: test-token-<userId>
        when(mock.generateToken(anyLong(), anyString(), anyString())).thenAnswer(invocation -> 
            "test-token-" + invocation.getArgument(0));
            
        // Predicatable token extraction
        when(mock.extractUserId(anyString())).thenAnswer(invocation -> {
            String token = invocation.getArgument(0);
            if (token != null && token.startsWith("test-token-")) {
                try {
                    return Long.parseLong(token.substring(11));
                } catch (NumberFormatException e) {
                    return null;
                }
            }
            return null;
        });
        
        return mock;
    }

    @Bean
    @Primary
    public SecurityFilterChain testSecurityFilterChain(HttpSecurity http, JwtAuthFilter jwtAuthFilter) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth.anyRequest().permitAll()) // Permit all but filter still runs
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        
        // Explicitly NOT configuring oauth2Login() to disable it in tests
        return http.build();
    }
}
