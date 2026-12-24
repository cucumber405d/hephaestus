package de.ibikus.appa.hephaestus.advisor.assistant.adapter.in.web;

import de.ibikus.appa.hephaestus.advisor.assistant.domain.AnswerNotFoundException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.BudgetExhaustedException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.HandbookNotReadyException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.InvalidRequestException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ModelUnavailableException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.OfferChangedException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ProposalExpiredException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ProposalNotFoundException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.WorkshopUnavailableException;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Every error leaves the service as RFC 9457 Problem Details with a stable {@code type}, as in 02. */
@RestControllerAdvice
class ProblemDetailsAdvice extends ResponseEntityExceptionHandler {

    private static final String TYPE_BASE = "https://hephaestus.ibikus.de/problems/";

    private static final Logger LOG = LoggerFactory.getLogger(ProblemDetailsAdvice.class);

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail invalidRequest(InvalidRequestException ex) {
        return problem(HttpStatus.BAD_REQUEST, "invalid-request", "Invalid request", ex.getMessage());
    }

    /** The model or the handbook may be back in a moment: 503, and the caller may try again. */
    @ExceptionHandler(ModelUnavailableException.class)
    ProblemDetail modelUnavailable(ModelUnavailableException ex) {
        LOG.warn("{}: {}", ex.getMessage(), String.valueOf(ex.getCause()));
        return problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                "model-unavailable",
                "Model unavailable",
                "The assistant is not available at the moment");
    }

    @ExceptionHandler(HandbookNotReadyException.class)
    ProblemDetail notReady(HandbookNotReadyException ex) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "not-ready", "Not ready", ex.getMessage());
    }

    @ExceptionHandler(WorkshopUnavailableException.class)
    ProblemDetail workshopUnavailable(WorkshopUnavailableException ex) {
        LOG.warn("{}: {}", ex.getMessage(), String.valueOf(ex.getCause()));
        return problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                "workshop-unavailable",
                "Workshop unavailable",
                "The workshop does not answer; confirming again is safe");
    }

    @ExceptionHandler(ProposalNotFoundException.class)
    ProblemDetail proposalNotFound(ProposalNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "not-found", "Not found", ex.getMessage());
    }

    @ExceptionHandler(ProposalExpiredException.class)
    ProblemDetail proposalExpired(ProposalExpiredException ex) {
        return problem(HttpStatus.GONE, "proposal-expired", "Proposal expired", ex.getMessage());
    }

    @ExceptionHandler(AnswerNotFoundException.class)
    ProblemDetail answerNotFound(AnswerNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "not-found", "Not found", ex.getMessage());
    }

    @ExceptionHandler(BudgetExhaustedException.class)
    ResponseEntity<ProblemDetail> budgetExhausted(BudgetExhaustedException ex) {
        var response = ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS);
        if (ex.retryAfter() != null) {
            response.header(
                    HttpHeaders.RETRY_AFTER, String.valueOf(ex.retryAfter().toSeconds()));
        }
        return response.body(
                problem(HttpStatus.TOO_MANY_REQUESTS, "budget-exhausted", "Budget exhausted", ex.getMessage()));
    }

    @ExceptionHandler(OfferChangedException.class)
    ProblemDetail offerChanged(OfferChangedException ex) {
        var problem = problem(HttpStatus.CONFLICT, "offer-changed", "Offer changed", ex.getMessage());
        problem.setProperty("price", ex.price());
        problem.setProperty("stock", ex.stock());
        return problem;
    }

    /** No connection or no answer in time: the customer may try again, so 503 and not 500. */
    @ExceptionHandler({DataAccessResourceFailureException.class, QueryTimeoutException.class})
    ProblemDetail storeUnavailable(DataAccessException ex) {
        LOG.warn("PostgreSQL does not answer: {}", ex.getMessage());
        return problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                "store-unavailable",
                "Store unavailable",
                "The assistant is not available at the moment");
    }

    /** Last resort: the message stays in the log, it may carry host names. */
    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception ex) {
        LOG.error("Unexpected error", ex);
        return problem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "internal-error",
                "Internal error",
                "The request could not be processed; the error has been logged");
    }

    /** Spring's own problems (malformed JSON, missing or mistyped parameter, 415, ...) get a type by status. */
    @Override
    protected @Nullable ResponseEntity<Object> handleExceptionInternal(
            Exception ex, @Nullable Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var response = super.handleExceptionInternal(ex, body, headers, status, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            problem.setType(URI.create(TYPE_BASE + slug(status)));
        }
        return response;
    }

    private static ProblemDetail problem(HttpStatus status, String slug, String title, @Nullable String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(TYPE_BASE + slug));
        problem.setTitle(title);
        return problem;
    }

    private static String slug(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> "invalid-request";
            case 404 -> "not-found";
            case 405 -> "method-not-allowed";
            case 415 -> "unsupported-media-type";
            default -> "error";
        };
    }
}
