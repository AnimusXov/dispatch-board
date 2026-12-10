import { isApiError } from './errors';

export const STALE_VERSION_MESSAGE = 'This incident was changed by someone else — reloaded.';

/** Operator-facing text for a failed request. */
export function describeError(error: unknown): string {
  if (!isApiError(error)) return 'Something went wrong. Please try again.';
  switch (error.code) {
    case 'STALE_VERSION':
      return STALE_VERSION_MESSAGE;
    case 'INVALID_TRANSITION':
      return `That status change is not allowed: ${error.detail}`;
    case 'UNIT_BUSY':
      return 'That unit is no longer available. Pick another unit.';
    case 'NETWORK_ERROR':
      return error.detail;
  }
  switch (error.status) {
    case 403:
      return 'You do not have permission to do that.';
    case 404:
      return 'Not found. It may have been removed or belongs to another agency.';
    default:
      return error.detail;
  }
}
