package com.peakpass.exception;

public class MailConfigurationException extends RuntimeException {

    public MailConfigurationException(String message) {
        super(message);
    }

    public MailConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}
