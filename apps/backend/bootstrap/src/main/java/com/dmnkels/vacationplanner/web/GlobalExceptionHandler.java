package com.dmnkels.vacationplanner.web;

import com.dmnkels.vacationplanner.common.error.ForbiddenOperationException;
import com.dmnkels.vacationplanner.common.error.GoneException;
import com.dmnkels.vacationplanner.common.error.NotFoundException;
import com.dmnkels.vacationplanner.common.error.UnauthenticatedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Einheitliches Fehlerformat für alle Module: RFC 9457 {@code ProblemDetail} (ADR-0011).
 * Spring-eigene Fehler (Validierung, kaputtes JSON, falsche Typen) erledigt die Basisklasse.
 *
 * <ul>
 *   <li>NotFoundException → 404 · ForbiddenOperationException → 403 · UnauthenticatedException → 401
 *   <li>IllegalArgumentException (Eingabe verletzt Dom&auml;nenregel) → 422
 *   <li>IllegalStateException (Aktion im aktuellen Zustand nicht erlaubt) → 409
 *   <li>Constraint-/Locking-Konflikte der Datenbank → 409
 * </ul>
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(NotFoundException.class)
    public ProblemDetail notFound(NotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Nicht gefunden", ex.getMessage());
    }

    @ExceptionHandler(GoneException.class)
    public ProblemDetail gone(GoneException ex) {
        return problem(HttpStatus.GONE, "Nicht mehr verfügbar", ex.getMessage());
    }

    @ExceptionHandler(ForbiddenOperationException.class)
    public ProblemDetail forbidden(ForbiddenOperationException ex) {
        return problem(HttpStatus.FORBIDDEN, "Nicht erlaubt", ex.getMessage());
    }

    @ExceptionHandler(UnauthenticatedException.class)
    public ProblemDetail unauthenticated(UnauthenticatedException ex) {
        return problem(HttpStatus.UNAUTHORIZED, "Nicht angemeldet", ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail invalidInput(IllegalArgumentException ex) {
        return problem(HttpStatus.UNPROCESSABLE_ENTITY, "Ungültige Eingabe", ex.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ProblemDetail conflictingState(IllegalStateException ex) {
        log.debug("Zustandskonflikt: {}", ex.getMessage());
        return problem(HttpStatus.CONFLICT, "Aktion nicht möglich", ex.getMessage());
    }

    @ExceptionHandler({DataIntegrityViolationException.class, OptimisticLockingFailureException.class})
    public ProblemDetail dataConflict(Exception ex) {
        log.warn("Datenkonflikt: {}", ex.getMessage());
        return problem(HttpStatus.CONFLICT, "Konflikt",
                "Die Änderung steht im Widerspruch zu bestehenden Daten. Bitte neu laden und erneut versuchen.");
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(title);
        return pd;
    }
}
