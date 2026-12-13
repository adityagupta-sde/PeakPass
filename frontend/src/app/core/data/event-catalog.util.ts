import { EventSummary } from '../models/peakpass.models';
import { environment } from '../../../environments/environment';

export const PEAKPASS_CATEGORIES = [
  'Music Concerts',
  'Live Shows',
  'Bhajan & Spiritual',
  'Christmas Celebrations',
  'New Year Eve',
  'Comedy Shows',
  'Festivals'
] as const;

const NO_IMAGE_PLACEHOLDER =
  'data:image/svg+xml;utf8,' +
  encodeURIComponent(
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 450">` +
      `<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">` +
      `<stop offset="0%" stop-color="#171724"/><stop offset="100%" stop-color="#221936"/>` +
      `</linearGradient></defs>` +
      `<rect width="800" height="450" fill="url(#g)"/>` +
      `<rect x="330" y="165" width="140" height="96" rx="12" fill="none" stroke="#6d5cae" stroke-width="4" opacity="0.7"/>` +
      `<circle cx="368" cy="198" r="10" fill="#a78bfa" opacity="0.75"/>` +
      `<path d="M342 246 L382 212 L410 234 L430 218 L458 246" fill="none" stroke="#a78bfa" stroke-width="4" opacity="0.75"/>` +
      `<text x="400" y="294" text-anchor="middle" font-family="Arial,sans-serif" font-size="18" fill="#9ca3af">PeakPass Event</text>` +
    `</svg>`
  );

export function resolveMediaUrl(rawUrl?: string | null): string {
  const trimmed = (rawUrl ?? '').trim();
  if (!trimmed) {
    return NO_IMAGE_PLACEHOLDER;
  }
  if (trimmed.startsWith('/api/') && environment.apiBaseUrl.startsWith('http')) {
    const backendOrigin = environment.apiBaseUrl.replace(/\/api\/?$/, '');
    return `${backendOrigin}${trimmed}`;
  }
  return trimmed;
}

export function displayCategory(event: Pick<EventSummary, 'name' | 'category'>): string {
  if (event.category && event.category !== 'Live Event') {
    return event.category;
  }
  const n = event.name.toLowerCase();
  if (n.includes('bhajan') || n.includes('spiritual')) return 'Bhajan & Spiritual';
  if (n.includes('christmas')) return 'Christmas Celebrations';
  if (n.includes('new year')) return 'New Year Eve';
  if (n.includes('comedy')) return 'Comedy Shows';
  if (n.includes('holi') || n.includes('diwali') || n.includes('festival')) return 'Festivals';
  if (n.includes('sufi')) return 'Live Shows';
  return 'Music Concerts';
}

export function resolveEventPoster(_name: string, _category?: string | null, bannerUrl?: string | null): string {
  return resolveMediaUrl(bannerUrl);
}
