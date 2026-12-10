/**
 * The single fetch wrapper used by every API call: attaches the bearer token,
 * serialises JSON, turns non-2xx responses into a typed ApiError and validates
 * successful bodies with a zod schema.
 */
import type { z } from 'zod/mini';
import { tokenStore } from '../auth/tokenStore';
import { ApiError, parseApiError } from './errors';

type UnauthorizedHandler = () => void;
let onUnauthorized: UnauthorizedHandler | null = null;

/** Registered by the auth layer: called when an authenticated call returns 401. */
export function setUnauthorizedHandler(handler: UnauthorizedHandler | null): void {
  onUnauthorized = handler;
}

export interface RequestOptions<S extends z.ZodMiniType | undefined> {
  method?: 'GET' | 'POST' | 'PATCH' | 'PUT' | 'DELETE';
  body?: unknown;
  query?: string;
  signal?: AbortSignal;
  /** Response schema. Omit for 204/no-content endpoints. */
  schema?: S;
  /** Skip the bearer token (login). */
  anonymous?: boolean;
}

function toUrl(path: string, query?: string): string {
  const base = typeof window !== 'undefined' ? window.location.origin : 'http://localhost';
  const url = new URL(path, base);
  if (query) url.search = query;
  return url.toString();
}

export async function request<S extends z.ZodMiniType | undefined = undefined>(
  path: string,
  options: RequestOptions<S> = {},
): Promise<S extends z.ZodMiniType ? z.infer<S> : void> {
  const { method = 'GET', body, query, signal, schema, anonymous = false } = options;
  const headers: Record<string, string> = { Accept: 'application/json, application/problem+json' };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const token = tokenStore.get();
  if (!anonymous && token) headers.Authorization = `Bearer ${token}`;

  let response: Response;
  try {
    response = await fetch(toUrl(path, query), {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      signal,
    });
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw e;
    throw new ApiError({
      status: 0,
      code: 'NETWORK_ERROR',
      detail: 'Cannot reach the server. Check your connection.',
    });
  }

  if (!response.ok) {
    const error = await parseApiError(response);
    if (error.status === 401 && !anonymous) onUnauthorized?.();
    throw error;
  }

  if (!schema || response.status === 204) {
    return undefined as S extends z.ZodMiniType ? z.infer<S> : void;
  }

  const json: unknown = await response.json();
  const parsed = schema.safeParse(json);
  if (!parsed.success) {
    console.error(`Unexpected response shape from ${method} ${path}`, parsed.error);
    throw new ApiError({
      status: response.status,
      code: 'INVALID_RESPONSE',
      detail: 'The server sent an unexpected response.',
    });
  }
  return parsed.data as S extends z.ZodMiniType ? z.infer<S> : void;
}
