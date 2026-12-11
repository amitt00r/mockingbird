package com.mockinterviewer.common;

import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.NoCredentialsException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.mockinterviewer.ai.AiProvider;
import com.mockinterviewer.speech.WhisperException;
import com.openai.errors.OpenAIException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@RequiredArgsConstructor
@Slf4j
public class ApiExceptionHandler
{

    private final AiProvider provider;

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail notFound(NotFoundException e)
    {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(BadRequestException.class)
    ProblemDetail badRequest(BadRequestException e)
    {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(ConflictException.class)
    ProblemDetail conflict(ConflictException e)
    {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    /**
     * Another request holds the interview's row lock (an answer is being scored): a duplicate submit fails fast
     * instead of waiting for the AI call, and is never applied twice.
     */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    ProblemDetail busy(PessimisticLockingFailureException e)
    {
        log.info("Request refused: another request holds the lock ({})", e.getClass().getSimpleName());
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "This interview is still processing your previous answer. Try again in a moment.");
    }

    /** All field problems at once, as {@code errors: {field: message}}, so a form can mark every field. */
    @ExceptionHandler(ValidationException.class)
    ProblemDetail validation(ValidationException e)
    {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        problem.setProperty("errors", e.getErrors());
        return problem;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalid(MethodArgumentNotValidException e)
    {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getField() + " " + err.getDefaultMessage())
                .reduce((a, b) -> a + "; " + b)
                .orElse("Invalid request");
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
    }

    @ExceptionHandler({UnauthorizedException.class, NoCredentialsException.class,
            com.openai.errors.UnauthorizedException.class})
    ProblemDetail aiAuth(RuntimeException e)
    {
        log.error("{} API authentication failed", provider.displayName(), e);
        return aiAuthProblem();
    }

    @ExceptionHandler({RateLimitException.class, com.openai.errors.RateLimitException.class})
    ProblemDetail aiRateLimit(RuntimeException e)
    {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "AI service is rate limited. Try again in a moment.");
    }

    @ExceptionHandler({AnthropicException.class, OpenAIException.class})
    ProblemDetail aiFailure(RuntimeException e)
    {
        log.error("{} API call failed", provider.displayName(), e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                "AI service call failed: " + e.getMessage());
    }

    private ProblemDetail aiAuthProblem()
    {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                "AI service rejected the credentials. Is " + provider.apiKeyVariable() + " set for the backend?");
    }

    @ExceptionHandler(AiResponseException.class)
    ProblemDetail aiResponse(AiResponseException e)
    {
        log.warn("Unusable AI response: {}", e.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, e.getMessage());
    }

    @ExceptionHandler(WhisperException.class)
    ProblemDetail whisper(WhisperException e)
    {
        log.warn(e.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, e.getMessage());
    }
}
