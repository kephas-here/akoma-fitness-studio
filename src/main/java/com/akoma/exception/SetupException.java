package com.akoma.exception;

/** The database settings or the seed data the demo relies on are missing. */
public class SetupException extends RuntimeException {

    public SetupException(String message) {
        super(message);
    }
}
