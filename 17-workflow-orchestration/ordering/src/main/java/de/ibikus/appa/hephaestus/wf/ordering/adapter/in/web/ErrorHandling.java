package de.ibikus.appa.hephaestus.wf.ordering.adapter.in.web;

import de.ibikus.appa.hephaestus.wf.ordering.application.FlowsUnavailableException;
import de.ibikus.appa.hephaestus.wf.ordering.application.OrderNotFoundException;
import de.ibikus.appa.hephaestus.wf.ordering.application.OrderStateConflict;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Application exceptions to Problem Details. */
@RestControllerAdvice
class ErrorHandling {

    @ExceptionHandler(OrderNotFoundException.class)
    ProblemDetail notFound(OrderNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(OrderStateConflict.class)
    ProblemDetail conflict(OrderStateConflict e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(FlowsUnavailableException.class)
    ProblemDetail unavailable(FlowsUnavailableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }

    /** Unknown article, quantity below one. */
    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail invalid(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }
}
