/**
 * Typed representation of an RFC 7807 problem+json response.
 */
export type ApiErrorCode =
  | 'STALE_VERSION'
  | 'INVALID_TRANSITION'
  | 'UNIT_BUSY'
  | 'NETWORK_ERROR'
  // The server may introduce new codes; keep the type open.
  | (string & {});

export class ApiError extends Error {
  readonly status: number;
  readonly code: ApiErrorCode | null;
  readonly detail: string;
  /** Field-level validation messages, only present on 400 responses. */
  readonly errors: Record<string, string>;

  constructor(init: {
    status: number;
    code?: ApiErrorCode | null;
    detail: string;
    errors?: Record<string, string>;
  }) {
    super(init.detail);
    this.name = 'ApiError';
    this.status = init.status;
    this.code = init.code ?? null;
    this.detail = init.detail;
    this.errors = init.errors ?? {};
  }

  get isValidation(): boolean {
    return this.status === 400 && Object.keys(this.errors).length > 0;
  }
}

export function isApiError(e: unknown): e is ApiError {
  return e instanceof ApiError;
}

const DEFAULT_DETAIL: Record<number, string> = {
  400: 'The request was not valid.',
  401: 'Your session has expired. Please sign in again.',
  403: 'You do not have permission to do that.',
  404: 'Not found.',
  409: 'The request conflicts with the current state.',
  500: 'The server ran into a problem. Please try again.',
  502: 'The server is unreachable right now.',
  503: 'The service is temporarily unavailable.',
};

function asString(v: unknown): string | undefined {
  return typeof v === 'string' && v.trim() !== '' ? v : undefined;
}

function asErrorMap(v: unknown): Record<string, string> {
  if (v == null || typeof v !== 'object' || Array.isArray(v)) return {};
  const out: Record<string, string> = {};
  for (const [key, value] of Object.entries(v as Record<string, unknown>)) {
    if (typeof value === 'string') out[key] = value;
    else if (Array.isArray(value)) out[key] = value.filter((x) => typeof x === 'string').join(', ');
  }
  return out;
}

/**
 * Builds an ApiError from an already-read body. Exported separately so it can be
 * unit-tested without a Response object.
 */
export function apiErrorFromBody(status: number, body: unknown, statusText = ''): ApiError {
  const obj = body != null && typeof body === 'object' ? (body as Record<string, unknown>) : {};
  const bodyStatus = typeof obj.status === 'number' ? obj.status : undefined;
  const finalStatus = bodyStatus ?? status;
  return new ApiError({
    status: finalStatus,
    code: asString(obj.code) ?? null,
    detail:
      asString(obj.detail) ??
      asString(obj.title) ??
      DEFAULT_DETAIL[finalStatus] ??
      (asString(statusText) || `Request failed (${finalStatus}).`),
    errors: asErrorMap(obj.errors),
  });
}

/** Reads a failed Response and turns it into an ApiError, whatever its content type. */
export async function parseApiError(response: Response): Promise<ApiError> {
  const contentType = response.headers.get('content-type') ?? '';
  let body: unknown = null;
  if (contentType.includes('json')) {
    try {
      body = await response.json();
    } catch {
      body = null;
    }
  }
  return apiErrorFromBody(response.status, body, response.statusText);
}
