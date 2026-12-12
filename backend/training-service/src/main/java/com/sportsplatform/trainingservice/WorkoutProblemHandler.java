package com.sportsplatform.trainingservice;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import java.net.URI;

@RestControllerAdvice
class WorkoutProblemHandler {
    @ExceptionHandler({ResponseStatusException.class, MethodArgumentNotValidException.class,
            HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ProblemDetail handle(Exception exception) {
        HttpStatus status = exception instanceof ResponseStatusException response ? HttpStatus.valueOf(response.getStatusCode().value()) : HttpStatus.BAD_REQUEST;
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setType(URI.create("about:blank"));
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", status == HttpStatus.NOT_FOUND ? "WORKOUT_NOT_FOUND" : "INVALID_REQUEST");
        return problem;
    }
}

