package dev.queryforge.api;

import dev.queryforge.domain.ApiError;
import dev.queryforge.service.ChallengeNotFoundException;
import dev.queryforge.service.BenchmarkBusyException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(ChallengeNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(ChallengeNotFoundException exception) {
        return response(HttpStatus.NOT_FOUND, "CHALLENGE_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(BenchmarkBusyException.class)
    public ResponseEntity<ApiError> handleBusy(BenchmarkBusyException exception) {
        return response(HttpStatus.CONFLICT, "BENCHMARK_BUSY",
                "Another benchmark is running. Please wait a few seconds and retry.");
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ApiError> handleDatabase(DataAccessException exception) {
        return response(HttpStatus.SERVICE_UNAVAILABLE, "DATABASE_BENCHMARK_FAILED",
                "PostgreSQL could not complete this benchmark. Check that the database is healthy, then retry.");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleInvalidPlan(IllegalArgumentException exception) {
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "PLAN_ANALYSIS_FAILED",
                "The execution plan could not be interpreted. Please retry the challenge.");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception exception) {
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "Something unexpected happened. Please retry, and check the backend logs if it continues.");
    }

    private ResponseEntity<ApiError> response(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(new ApiError(message, code, Instant.now()));
    }
}
