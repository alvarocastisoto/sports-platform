package com.sportsplatform.trainingservice;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import java.net.URI;

@RestControllerAdvice
class WorkoutProblemHandler {
    @ExceptionHandler({ResponseStatusException.class, MethodArgumentNotValidException.class,
            MissingServletRequestParameterException.class, HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ProblemDetail handle(Exception exception) {
        HttpStatus status = exception instanceof ResponseStatusException response ? HttpStatus.valueOf(response.getStatusCode().value()) : HttpStatus.BAD_REQUEST;
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setType(URI.create("about:blank"));
        problem.setTitle(status.getReasonPhrase());
        String code = switch (status) {
            case NOT_FOUND -> exception instanceof ResponseStatusException response
                    && "EXERCISE_NOT_FOUND".equals(response.getReason()) ? "EXERCISE_NOT_FOUND" : "WORKOUT_NOT_FOUND";
            case CONFLICT -> exception instanceof ResponseStatusException response
                    && "WORKOUT_REVISION_CONFLICT".equals(response.getReason())
                    ? "WORKOUT_REVISION_CONFLICT" : "DUPLICATE_EXERCISE";
            default -> "INVALID_REQUEST";
        };
        problem.setProperty("code", code);
        return problem;
    }
}
