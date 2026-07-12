package dev.kimbopulus.crawler.model;

public enum FailureType {
    NONE,
    INVALID_URL,
    DNS,
    CONNECTION,
    TIMEOUT,
    INTERRUPTED,
    HTTP_ERROR,
    TOO_LARGE,
    IO_ERROR,
    POLICY_BLOCKED,
    UNKNOWN
}

