package com.lockkiyajaye.service;

public interface EmailService {
    /**
     * Sends a simple email message.
     *
     * @param to      Recipient email address
     * @param subject Email subject
     * @param body    Email body content
     */
    void sendEmail(String to, String subject, String body);
}
