package io.github.auticad.retailapi.web;

import io.github.auticad.retailapi.ai.AiUnavailableException;
import io.github.auticad.retailapi.ai.QuotaExceededException;
import io.github.auticad.retailapi.domain.exception.DataImportException;
import io.github.auticad.retailapi.domain.exception.InsufficientStockException;
import io.github.auticad.retailapi.domain.weather.WeatherException;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.format.DateTimeParseException;

/**
 * Tutti gli errori delle API escono nel formato standard Problem Details (RFC 9457): {@code title}, {@code status}, {@code detail}.
 * Il {@code detail} è scritto per l'utente; l'errore tecnico completo va solo nel log del server, mai nella risposta.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ProblemDetail api(ApiException e) {
        return problem(e.status(), e.getMessage());
    }

    @ExceptionHandler({IllegalArgumentException.class, DateTimeParseException.class, ConstraintViolationException.class,
            MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class})
    ProblemDetail badRequest(Exception e) {
        String detail = e instanceof DateTimeParseException ? "data non valida: " + ((DateTimeParseException) e).getParsedString()
                : e instanceof HttpMessageNotReadableException ? "corpo della richiesta non valido"
                : e instanceof MethodArgumentTypeMismatchException m ? "valore non valido per il parametro '" + m.getName() + "'"
                : e.getMessage();
        return problem(HttpStatus.BAD_REQUEST, detail);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validation(MethodArgumentNotValidException e) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage()).sorted().reduce((a, b) -> a + "; " + b).orElse("richiesta non valida");
        return problem(HttpStatus.BAD_REQUEST, detail);
    }

    @ExceptionHandler(InsufficientStockException.class)
    ProblemDetail stock(InsufficientStockException e) {
        return problem(HttpStatus.CONFLICT, String.format("Vendita annullata: richiesti %d pezzi di %s, disponibili %d.",
                e.getRequested(), e.getSku(), e.getAvailable()));
    }

    @ExceptionHandler(DataImportException.class)
    ProblemDetail dataImport(DataImportException e) {
        log.warn("importazione non riuscita: {}", e.getMessage());
        return problem(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    ProblemDetail state(IllegalStateException e) {
        return problem(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(WeatherException.class)
    ProblemDetail weather(WeatherException e) {
        log.warn("meteo non disponibile: {}", e.getMessage());
        return problem(HttpStatus.BAD_GATEWAY, "Servizio meteo non disponibile: riprova più tardi.");
    }

    @ExceptionHandler(QuotaExceededException.class)
    ProblemDetail quota(QuotaExceededException e) {
        ProblemDetail p = problem(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
        p.setProperty("limit", e.limit());
        return p;
    }

    @ExceptionHandler(AiUnavailableException.class)
    ProblemDetail ai(AiUnavailableException e) {
        log.warn("funzione AI non disponibile: {}", e.getMessage());
        return problem(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }

    /** Un @PreAuthorize negato lancia l'eccezione dentro il controller: senza questo metodo finirebbe nel 500 generico. */
    @ExceptionHandler(org.springframework.security.authorization.AuthorizationDeniedException.class)
    public ProblemDetail denied(org.springframework.security.authorization.AuthorizationDeniedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Operazione non consentita per il tuo ruolo.");
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail other(Exception e) {
        log.error("errore non previsto", e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Errore interno. Il dettaglio è nel log del server.");
    }

    private static ProblemDetail problem(HttpStatus status, String detail) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(status, detail);
        p.setTitle(status.getReasonPhrase());
        return p;
    }
}
