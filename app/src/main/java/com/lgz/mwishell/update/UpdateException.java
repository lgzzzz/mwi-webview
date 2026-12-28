package com.lgz.mwishell.update;

/** A user-facing failure while checking, downloading or verifying an app update. */
public class UpdateException extends Exception {

    public UpdateException(String message) {
        super(message);
    }

    public UpdateException(String message, Throwable cause) {
        super(message, cause);
    }
}
