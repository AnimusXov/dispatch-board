package io.github.animusxov.dispatch.common.error;

/**
 * A business error that maps to a problem response: the HTTP status comes from the code.
 * Thrown by services; translated by {@link ApiExceptionHandler}.
 */
public class ApiException extends RuntimeException {

    private final ErrorCode code;

    public ApiException(ErrorCode code, String detail) {
        super(detail);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }

    public static ApiException notFound(String what, long id) {
        return new ApiException(ErrorCode.NOT_FOUND, what + " " + id + " not found");
    }

    public static ApiException staleVersion() {
        return new ApiException(ErrorCode.STALE_VERSION, "Incident was changed by someone else");
    }
}
