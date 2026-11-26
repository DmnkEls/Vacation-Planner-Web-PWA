package com.dmnkels.vacationplanner.common.error;

/** Principal fehlt oder ist unbrauchbar → HTTP 401. */
public class UnauthenticatedException extends RuntimeException {

    public UnauthenticatedException(String message) {
        super(message);
    }
}
