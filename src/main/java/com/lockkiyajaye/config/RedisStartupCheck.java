package com.lockkiyajaye.config;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.Properties;

@Component
@RequiredArgsConstructor
@Slf4j
public class RedisStartupCheck {

    private final RedisTemplate<String, String> redisTemplate;

    @Value("${spring.data.redis.database:0}")
    private int redisDatabaseIndex;

    @PostConstruct
    public void verifyKeyspaceNotificationsEnabled() {
        try (RedisConnection connection = Objects.requireNonNull(redisTemplate.getConnectionFactory()).getConnection()) {
            // Correct way to read config is via serverCommands().getConfig
            Properties configOutput = connection.serverCommands().getConfig("notify-keyspace-events");
            
            if (configOutput == null) {
                log.warn("Redis CONFIG GET notify-keyspace-events returned null. Skipping automated verification.");
                return;
            }

            String events = configOutput.getProperty("notify-keyspace-events", "");
            if (!events.contains("E") || !events.contains("x")) {
                throw new IllegalStateException("Redis keyspace notifications are not correctly enabled on DB " + redisDatabaseIndex + 
                        ". Must contain 'Ex'. Detected: '" + events + "'");
            }
            log.info("Redis keyspace notifications verified on DB {}. Current setting: {}", redisDatabaseIndex, events);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Failed to retrieve Redis configuration for DB {}. " + 
                     "Ensure keyspace notifications are enabled via Parameter Group (e.g., ElastiCache).", 
                     redisDatabaseIndex, e);
        }
    }
}
