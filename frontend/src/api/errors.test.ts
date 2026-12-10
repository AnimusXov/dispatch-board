import { describe, expect, it } from 'vitest';
import { ApiError, apiErrorFromBody, isApiError, parseApiError } from './errors';

const problemResponse = (status: number, body: unknown, contentType = 'application/problem+json') =>
  new Response(typeof body === 'string' ? body : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': contentType },
  });

describe('parseApiError', () => {
  it('reads an RFC 7807 problem with a code', async () => {
    const error = await parseApiError(
      problemResponse(409, {
        type: 'about:blank',
        title: 'Conflict',
        status: 409,
        detail: 'Incident was changed by someone else',
        code: 'STALE_VERSION',
      }),
    );
    expect(error).toBeInstanceOf(ApiError);
    expect(isApiError(error)).toBe(true);
    expect(error).toMatchObject({
      status: 409,
      code: 'STALE_VERSION',
      detail: 'Incident was changed by someone else',
      errors: {},
    });
  });

  it('keeps field errors from a 400 validation problem', async () => {
    const error = await parseApiError(
      problemResponse(400, {
        title: 'Bad Request',
        status: 400,
        detail: 'Validation failed',
        errors: { address: 'size must be between 3 and 200', type: 'must not be null' },
      }),
    );
    expect(error.isValidation).toBe(true);
    expect(error.code).toBeNull();
    expect(error.errors).toEqual({
      address: 'size must be between 3 and 200',
      type: 'must not be null',
    });
  });

  it('falls back to the title when there is no detail', async () => {
    const error = await parseApiError(problemResponse(403, { title: 'Forbidden', status: 403 }));
    expect(error.detail).toBe('Forbidden');
  });

  it('handles non-JSON error bodies (e.g. a proxy error page)', async () => {
    const error = await parseApiError(
      new Response('<html>Bad gateway</html>', {
        status: 502,
        statusText: 'Bad Gateway',
        headers: { 'Content-Type': 'text/html' },
      }),
    );
    expect(error.status).toBe(502);
    expect(error.code).toBeNull();
    expect(error.detail).toBe('The server is unreachable right now.');
  });

  it('survives a malformed JSON body', async () => {
    const error = await parseApiError(problemResponse(500, '{not json'));
    expect(error.status).toBe(500);
    expect(error.detail).toMatch(/server ran into a problem/i);
  });
});

describe('apiErrorFromBody', () => {
  it('ignores non-string error values and joins arrays', () => {
    const error = apiErrorFromBody(400, {
      errors: { address: ['too short', 'required'], count: 3 },
    });
    expect(error.errors).toEqual({ address: 'too short, required' });
  });

  it('uses a generic message for unknown statuses', () => {
    expect(apiErrorFromBody(418, null).detail).toBe('Request failed (418).');
  });
});
