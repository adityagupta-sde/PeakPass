import { HttpErrorResponse } from '@angular/common/http';
import { ApiErrorResponse } from '../models/peakpass.models';

export function extractErrorMessage(err: unknown, fallback = 'Something went wrong. Please try again.'): string {
  if (err instanceof HttpErrorResponse) {
    const body = err.error as Partial<ApiErrorResponse> | string | null;
    if (body && typeof body === 'object') {
      if (body.validationErrors) {
        const details = Object.values(body.validationErrors).join(' · ');
        if (details) return details;
      }
      if (body.message) return body.message;
    }
    if (typeof body === 'string' && body.trim()) {
      return body;
    }
    if (err.status === 0) {
      return 'Unable to reach PeakPass server. Check that the backend is running.';
    }
    if (err.status === 401) {
      return 'Your session has expired. Please log in again.';
    }
    return `Request failed (${err.status})`;
  }
  if (err instanceof Error && !(err instanceof TypeError) && !(err instanceof SyntaxError)) {
    return err.message || fallback;
  }
  return fallback;
}
