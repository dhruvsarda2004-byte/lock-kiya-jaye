package com.lockkiyajaye.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class MockEmailService implements EmailService {

    @Override
    public void sendEmail(String to, String subject, String body) {
        log.info("\n" +
                "╔════════════════════════ [MOCK EMAIL SENT] ════════════════════════╗\n" +
                "║ TO:      {}\n" +
                "║ SUBJECT: {}\n" +
                "╠═══════════════════════════════════════════════════════════════════╣\n" +
                "║ BODY:\n" +
                "║ {}\n" +
                "╚═══════════════════════════════════════════════════════════════════╝",
                to, subject, body.replace("\n", "\n║ "));
    }
}
