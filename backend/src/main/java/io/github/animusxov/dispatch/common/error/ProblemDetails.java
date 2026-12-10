package io.github.animusxov.dispatch.common.error;

import java.util.Map;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/** Builds the RFC 7807 bodies described in the API contract. */
public final class ProblemDetails {

    private ProblemDetails() {
    }

    public static ProblemDetail of(ErrorCode code, String detail) {
        return of(code.status(), code, detail);
    }

    public static ProblemDetail of(HttpStatusCode status, ErrorCode code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code.name());
        return problem;
    }

    public static ProblemDetail validation(Map<String, String> errors) {
        ProblemDetail problem = of(ErrorCode.VALIDATION_FAILED, "Request validation failed");
        problem.setProperty("errors", errors);
        return problem;
    }
}
