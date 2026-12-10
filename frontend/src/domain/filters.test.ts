import { describe, expect, it } from 'vitest';
import { buildIncidentQuery, DEFAULT_FILTERS, matchesFilters, normalizeFilters } from './filters';

describe('buildIncidentQuery', () => {
  it('defaults to open incidents and page size 50', () => {
    expect(buildIncidentQuery(DEFAULT_FILTERS)).toBe('status=DISPATCHED,NEW,ON_SCENE&size=50');
  });

  it('omits empty filters', () => {
    expect(buildIncidentQuery({ statuses: [], priorities: [], types: [], q: '  ' })).toBe(
      'size=50',
    );
  });

  it('comma-joins lists, de-duplicates, trims and encodes the search', () => {
    expect(
      buildIncidentQuery(
        { statuses: ['NEW'], priorities: ['P2', 'P1', 'P1'], types: ['FIRE'], q: ' oak & elm ' },
        null,
        20,
      ),
    ).toBe('status=NEW&priority=P1,P2&type=FIRE&q=oak%20%26%20elm&size=20');
  });

  it('appends an encoded cursor', () => {
    expect(buildIncidentQuery({ statuses: [], priorities: [], types: [], q: '' }, 'abc+/==')).toBe(
      'cursor=abc%2B%2F%3D%3D&size=50',
    );
  });

  it('produces the same string for equivalent filters', () => {
    const a = buildIncidentQuery({ ...DEFAULT_FILTERS, statuses: ['ON_SCENE', 'NEW'] });
    const b = buildIncidentQuery({ ...DEFAULT_FILTERS, statuses: ['NEW', 'ON_SCENE', 'NEW'] });
    expect(a).toBe(b);
  });
});

describe('normalizeFilters', () => {
  it('sorts, de-duplicates and trims', () => {
    expect(
      normalizeFilters({ statuses: ['NEW', 'CLOSED', 'NEW'], priorities: [], types: [], q: ' x ' }),
    ).toEqual({ statuses: ['CLOSED', 'NEW'], priorities: [], types: [], q: 'x' });
  });
});

describe('matchesFilters', () => {
  const incident = {
    status: 'NEW' as const,
    priority: 'P1' as const,
    type: 'FIRE' as const,
    address: '5 Mill Road',
    description: 'Smoke from roof',
  };

  it('matches on status, priority, type and case-insensitive text', () => {
    expect(matchesFilters(incident, DEFAULT_FILTERS)).toBe(true);
    expect(matchesFilters(incident, { ...DEFAULT_FILTERS, q: 'SMOKE' })).toBe(true);
    expect(matchesFilters(incident, { ...DEFAULT_FILTERS, q: 'mill' })).toBe(true);
    expect(matchesFilters(incident, { ...DEFAULT_FILTERS, q: 'oak' })).toBe(false);
    expect(matchesFilters(incident, { ...DEFAULT_FILTERS, priorities: ['P2'] })).toBe(false);
    expect(matchesFilters(incident, { ...DEFAULT_FILTERS, types: ['MEDICAL'] })).toBe(false);
    expect(matchesFilters({ ...incident, status: 'CLOSED' }, DEFAULT_FILTERS)).toBe(false);
  });
});
