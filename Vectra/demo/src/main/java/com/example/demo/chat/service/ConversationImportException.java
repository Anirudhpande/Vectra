package com.example.demo.chat.service;

import org.springframework.http.HttpStatus;

public class ConversationImportException extends RuntimeException {
    public enum Kind { INVALID_URL, UNAVAILABLE, UNSUPPORTED_FORMAT, EMPTY_CONVERSATION, FETCH_FAILED, IMPORT_TOO_LARGE, RATE_LIMITED, PERSISTENCE_FAILED }
    public enum Stage { DETECTION, FETCHING, PARSING, PERSISTENCE }
    private final Kind kind;
    private final Stage stage;
    private final String code;
    private String provider;
    private String hostname;
    private Integer upstreamStatus;

    public ConversationImportException(Kind kind, String message) { this(kind, message, null); }
    public ConversationImportException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.stage = switch (kind) {
            case INVALID_URL -> Stage.DETECTION;
            case UNAVAILABLE, FETCH_FAILED -> Stage.FETCHING;
            case UNSUPPORTED_FORMAT, EMPTY_CONVERSATION, IMPORT_TOO_LARGE -> Stage.PARSING;
            case RATE_LIMITED -> Stage.FETCHING;
            case PERSISTENCE_FAILED -> Stage.PERSISTENCE;
        };
        this.code = switch (kind) {
            case INVALID_URL -> "INVALID_SHARE_URL";
            case UNAVAILABLE -> "PUBLIC_SHARE_UNAVAILABLE";
            case FETCH_FAILED -> "PUBLIC_SHARE_FETCH_FAILED";
            case UNSUPPORTED_FORMAT -> "UNSUPPORTED_SHARE_FORMAT";
            case EMPTY_CONVERSATION -> "EMPTY_CONVERSATION";
            case IMPORT_TOO_LARGE -> "IMPORT_TOO_LARGE";
            case RATE_LIMITED -> "IMPORT_RATE_LIMITED";
            case PERSISTENCE_FAILED -> "IMPORT_PERSISTENCE_FAILED";
        };
    }
    public ConversationImportException withProvider(String provider) { this.provider = provider; return this; }
    public ConversationImportException withHostname(String hostname) { this.hostname = hostname; return this; }
    public ConversationImportException withUpstreamStatus(int status) { this.upstreamStatus = status; return this; }
    public Kind getKind() { return kind; }
    public Stage getStage() { return stage; }
    public String getCode() { return code; }
    public String getProvider() { return provider; }
    public String getHostname() { return hostname; }
    public Integer getUpstreamStatus() { return upstreamStatus; }
    public HttpStatus getStatus() {
        return switch (kind) {
            case INVALID_URL -> HttpStatus.BAD_REQUEST;
            case EMPTY_CONVERSATION, UNSUPPORTED_FORMAT -> HttpStatus.UNPROCESSABLE_CONTENT;
            case IMPORT_TOO_LARGE -> HttpStatus.PAYLOAD_TOO_LARGE;
            case RATE_LIMITED -> HttpStatus.TOO_MANY_REQUESTS;
            case UNAVAILABLE -> HttpStatus.NOT_FOUND;
            case FETCH_FAILED -> HttpStatus.BAD_GATEWAY;
            case PERSISTENCE_FAILED -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
    }
}
