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
      `<rect width="800" height="450" fill="#1A1C20"/>` +
      `<rect x="330" y="165" width="140" height="96" rx="8" fill="none" stroke="#303238" stroke-width="4"/>` +
      `<circle cx="368" cy="198" r="10" fill="#A1A1AA" opacity="0.7"/>` +
      `<path d="M342 246 L382 212 L410 234 L430 218 L458 246" fill="none" stroke="#A1A1AA" stroke-width="4" opacity="0.7"/>` +
      `<text x="400" y="294" text-anchor="middle" font-family="Arial,sans-serif" font-size="18" fill="#A1A1AA">PeakPass Event</text>` +
    `</svg>`
  );

const FALLBACK_EVENT_SEEDS: Array<{
  id: number;
  name: string;
  description: string;
  venue: string;
  city: string;
  eventDate: string;
  category: string;
  bannerUrl: string;
  featured: boolean;
}> = [
  {
    id: -1,
    name: 'PeakPass Live Concert',
    description: 'Headline live arena concert showcase with curated sound production and stage lighting.',
    venue: 'NSCI Dome, Worli',
    city: 'Mumbai',
    eventDate: '2027-02-14T19:00:00',
    category: 'Music Concerts',
    bannerUrl: '/images/events/peakpass-live.webp',
    featured: true
  },
  {
    id: -2,
    name: 'Arijit Singh Live in Concert',
    description: 'Symphonic acoustic arrangements and live orchestral concert showcase.',
    venue: 'DY Patil Stadium',
    city: 'Navi Mumbai',
    eventDate: '2027-01-18T19:00:00',
    category: 'Music Concerts',
    bannerUrl: '/images/events/arijit-concert.webp',
    featured: true
  },
  {
    id: -3,
    name: 'Bollywood Music Night',
    description: 'High-energy Bollywood dancefloor anthems, live ensemble performance, and full arena stage production.',
    venue: 'JLN Stadium Grounds',
    city: 'New Delhi',
    eventDate: '2027-01-24T20:00:00',
    category: 'Music Concerts',
    bannerUrl: '/images/events/bollywood-night.webp',
    featured: true
  },
  {
    id: -4,
    name: 'Sufi Music Evening',
    description: 'An intimate evening of soulful qawwali harmonies, harmonium melodies, and contemporary Sufi poetry.',
    venue: 'Siri Fort Auditorium',
    city: 'New Delhi',
    eventDate: '2027-01-10T19:30:00',
    category: 'Live Shows',
    bannerUrl: '/images/events/sufi-evening.webp',
    featured: true
  },
  {
    id: -5,
    name: 'Bhajan Sandhya',
    description: 'Peaceful evening of traditional bhajans, devotional chants, and ceremonial lamp lighting.',
    venue: 'ISKCON Cultural Auditorium',
    city: 'Bengaluru',
    eventDate: '2026-12-20T18:00:00',
    category: 'Bhajan & Spiritual',
    bannerUrl: '/images/events/bhajan-sandhya.webp',
    featured: false
  },
  {
    id: -6,
    name: 'Christmas Celebration',
    description: 'Festive choir performances, artisanal winter market stalls, and evening holiday lighting for families.',
    venue: 'Phoenix Marketcity Courtyard',
    city: 'Pune',
    eventDate: '2026-12-25T16:00:00',
    category: 'Christmas Celebrations',
    bannerUrl: '/images/events/christmas-carnival.webp',
    featured: true
  },
  {
    id: -7,
    name: 'New Year Celebration',
    description: 'Countdown gala with headline DJ sets, curated dining lounges, and midnight fireworks celebration.',
    venue: 'Taj Lands End Lawns',
    city: 'Mumbai',
    eventDate: '2026-12-31T21:00:00',
    category: 'New Year Eve',
    bannerUrl: '/images/events/new-year-eve.webp',
    featured: true
  },
  {
    id: -8,
    name: 'Holi Celebration',
    description: 'Open-air spring festival of colors with organic gulal, live dhol ensembles, and festive refreshments.',
    venue: 'Mahalaxmi Lawns',
    city: 'Pune',
    eventDate: '2027-03-04T11:00:00',
    category: 'Festivals',
    bannerUrl: '/images/events/holi-celebration.jpg',
    featured: true
  },
  {
    id: -9,
    name: 'Diwali Celebration',
    description: 'Festival of lights cultural evening with classical lamps, folk music, and festive artisan stalls.',
    venue: 'Dilli Haat Cultural Grounds',
    city: 'New Delhi',
    eventDate: '2027-10-29T18:30:00',
    category: 'Festivals',
    bannerUrl: '/images/events/diwali-celebration.jpg',
    featured: true
  },
  {
    id: -10,
    name: 'Stand-up Comedy Night',
    description: 'Fresh crowd-work and razor-sharp sets from touring Indian stand-up comics.',
    venue: 'Habitat Comedy Studio',
    city: 'Mumbai',
    eventDate: '2027-01-09T20:30:00',
    category: 'Comedy Shows',
    bannerUrl: '/images/events/comedy-night.webp',
    featured: false
  },
  {
    id: -11,
    name: 'Live Indie Music Festival',
    description: 'Two-stage open-air showcase of independent bands, synth acts, and folk-fusion collectives.',
    venue: 'Mahalaxmi Racecourse',
    city: 'Mumbai',
    eventDate: '2027-01-23T15:00:00',
    category: 'Festivals',
    bannerUrl: '/images/events/indie-festival.webp',
    featured: true
  },
  {
    id: -12,
    name: 'MIDNIGHT VOLTAGE 2027',
    description: 'Experience an electrifying EDM festival featuring DJ performances, electronic music, spectacular laser shows and immersive stage production.',
    venue: 'India Expo Centre',
    city: 'Greater Noida',
    eventDate: '2027-02-27T19:00:00',
    category: 'Music Concerts',
    bannerUrl: '/images/events/midnight-voltage-2027.jpg',
    featured: true
  },
  {
    id: -13,
    name: 'COMICVERSE INDIA 2027',
    description: 'Enter the world of anime, comics and gaming with cosplay competitions, gaming tournaments, character showcases and fan experiences.',
    venue: 'Yashobhoomi',
    city: 'New Delhi',
    eventDate: '2027-03-21T11:00:00',
    category: 'Live Shows',
    bannerUrl: '/images/events/comicverse-india-2027.jpg',
    featured: true
  },
  {
    id: -14,
    name: 'BITE & BEATS 2027',
    description: 'A lively night carnival combining India\'s favourite street foods, live music, food challenges and entertainment.',
    venue: 'Noida Stadium',
    city: 'Noida',
    eventDate: '2027-04-17T17:00:00',
    category: 'Festivals',
    bannerUrl: '/images/events/bite-and-beats-2027.jpg',
    featured: true
  }
];

export function matchLocalImageByName(name?: string | null): string | null {
  const n = (name ?? '').toLowerCase();
  if (!n) return null;
  if (n.includes('arijit')) return '/images/events/arijit-concert.webp';
  if (n.includes('bollywood')) return '/images/events/bollywood-night.webp';
  if (n.includes('sufi')) return '/images/events/sufi-evening.webp';
  if (n.includes('bhajan') || n.includes('spiritual')) return '/images/events/bhajan-sandhya.webp';
  if (n.includes('christmas')) return '/images/events/christmas-carnival.webp';
  if (n.includes('new year')) return '/images/events/new-year-eve.webp';
  if (n.includes('holi')) return '/images/events/holi-celebration.jpg';
  if (n.includes('diwali')) return '/images/events/diwali-celebration.jpg';
  if (n.includes('comedy')) return '/images/events/comedy-night.webp';
  if (n.includes('indie')) return '/images/events/indie-festival.webp';
  if (n.includes('peakpass')) return '/images/events/peakpass-live.webp';
  if (n.includes('midnight voltage')) return '/images/events/midnight-voltage-2027.jpg';
  if (n.includes('comicverse')) return '/images/events/comicverse-india-2027.jpg';
  if (n.includes('bite & beats') || n.includes('bite and beats')) return '/images/events/bite-and-beats-2027.jpg';
  return null;
}

export function resolveLocalCatalogImage(name?: string | null, category?: string | null): string | null {
  const byName = matchLocalImageByName(name);
  if (byName) return byName;
  const c = (category ?? '').toLowerCase();
  if (c.includes('bhajan') || c.includes('spiritual')) return '/images/events/bhajan-sandhya.webp';
  if (c.includes('christmas')) return '/images/events/christmas-carnival.webp';
  if (c.includes('new year')) return '/images/events/new-year-eve.webp';
  if (c.includes('comedy')) return '/images/events/comedy-night.webp';
  if (c.includes('festival')) return '/images/events/indie-festival.webp';
  if (c.includes('live show')) return '/images/events/sufi-evening.webp';
  if (c.includes('music') || c.includes('concert')) return '/images/events/peakpass-live.webp';
  return null;
}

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

export function resolveEventPoster(name: string, category?: string | null, bannerUrl?: string | null): string {
  const trimmed = (bannerUrl ?? '').trim();
  if (trimmed.startsWith('/images/events/')) {
    return trimmed;
  }
  const matchedByName = matchLocalImageByName(name);
  if (matchedByName) {
    return matchedByName;
  }
  if (trimmed) {
    return resolveMediaUrl(trimmed);
  }
  return resolveLocalCatalogImage(name, category) ?? NO_IMAGE_PLACEHOLDER;
}

export function fallbackPosterPlaceholder(): string {
  return NO_IMAGE_PLACEHOLDER;
}

export function createFallbackEvents(): EventSummary[] {
  const now = new Date().toISOString();
  return FALLBACK_EVENT_SEEDS.map((seed) => ({
    id: seed.id,
    name: seed.name,
    description: seed.description,
    venue: seed.venue,
    city: seed.city,
    eventDate: seed.eventDate,
    bookingOpensAt: null,
    status: 'ACTIVE',
    category: seed.category,
    bannerUrl: seed.bannerUrl,
    featured: seed.featured,
    hostName: null,
    startingPrice: null,
    totalCapacity: 0,
    availableTickets: 0,
    bookable: false,
    bookingState: 'SYNCING',
    primaryTag: 'PREVIEW',
    urgencyTag: null,
    createdAt: now,
    updatedAt: now,
    isFallback: true,
    isCached: false
  }));
}

export function serializeEventsForCache(list: EventSummary[]): EventSummary[] {
  return list
    .filter((ev) => ev.id > 0 && !ev.isFallback)
    .map((ev) => ({
      id: ev.id,
      name: ev.name,
      description: ev.description,
      venue: ev.venue,
      city: ev.city,
      eventDate: ev.eventDate,
      bookingOpensAt: ev.bookingOpensAt,
      status: ev.status,
      category: ev.category,
      bannerUrl: resolveLocalCatalogImage(ev.name, null) ?? ev.bannerUrl,
      featured: ev.featured,
      hostName: ev.hostName,
      // Strip live pricing and inventory counts so cached entries never act as booking authority.
      startingPrice: null,
      totalCapacity: 0,
      availableTickets: 0,
      bookable: false,
      bookingState: ev.bookingState === 'PAST' || ev.bookingState === 'CANCELLED' ? ev.bookingState : 'SYNCING',
      primaryTag: ev.bookingState === 'PAST' ? 'PAST' : ev.bookingState === 'CANCELLED' ? 'CANCELLED' : 'SYNCING',
      urgencyTag: null,
      createdAt: ev.createdAt,
      updatedAt: ev.updatedAt,
      isFallback: false,
      isCached: true
    }));
}

export function hydrateCachedEvents(raw: unknown): EventSummary[] | null {
  if (!Array.isArray(raw) || raw.length === 0) {
    return null;
  }
  const hydrated = raw
    .filter((item): item is EventSummary =>
      Boolean(
        item &&
          typeof item === 'object' &&
          typeof (item as EventSummary).id === 'number' &&
          (item as EventSummary).id > 0 &&
          typeof (item as EventSummary).name === 'string' &&
          typeof (item as EventSummary).venue === 'string'
      )
    )
    .map((ev) => ({
      ...ev,
      status: ev.status ?? 'ACTIVE',
      bannerUrl: resolveLocalCatalogImage(ev.name, null) ?? ev.bannerUrl,
      startingPrice: null,
      totalCapacity: 0,
      availableTickets: 0,
      bookable: false,
      bookingState: ev.bookingState === 'PAST' || ev.bookingState === 'CANCELLED' ? ev.bookingState : 'SYNCING',
      primaryTag: ev.bookingState === 'PAST' ? 'PAST' : ev.bookingState === 'CANCELLED' ? 'CANCELLED' : 'SYNCING',
      urgencyTag: null,
      isFallback: false,
      isCached: true
    }));
  const hasUpcoming = hydrated.some(
    (ev) => ev.status === 'ACTIVE' && ev.bookingState !== 'PAST' && ev.bookingState !== 'CANCELLED'
  );
  return hasUpcoming ? hydrated : null;
}
