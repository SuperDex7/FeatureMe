package Feat.FeatureMe.Service;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * A selling or buying problem the user should see, e.g. "Set up payouts
 * before selling". The message is always written for users, never internal
 * details, and is returned as {"error": message}.
 */
public class SaleException extends RuntimeException {

    private final HttpStatus status;

    public SaleException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    @RestControllerAdvice
    public static class Handler {
        @ExceptionHandler(SaleException.class)
        public ResponseEntity<Map<String, String>> handle(SaleException e) {
            return ResponseEntity.status(e.status()).body(Map.of("error", e.getMessage()));
        }
    }
}
