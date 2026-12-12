import { describe, expect, it } from 'vitest';
import { can } from './permissions';
import { addDays, describeAction, formatDate, frequencyLabel, humanize } from './format';
import { buildQuery } from '../services/http';

describe('permission matrix (SRS 3.5)', () => {
  it('lets only Admins manage users and see audit records', () => {
    expect(can({ role: 'ADMIN' }, 'manageUsers')).toBe(true);
    expect(can({ role: 'MANAGER' }, 'manageUsers')).toBe(false);
    expect(can({ role: 'ADMIN' }, 'viewAudit')).toBe(true);
    expect(can({ role: 'MANAGER' }, 'viewAudit')).toBe(false);
  });

  it('lets Admins and Managers manage assets, schedules and reviews', () => {
    for (const cap of ['manageAssets', 'manageSchedules', 'reviewWork', 'assignWork'] as const) {
      expect(can({ role: 'ADMIN' }, cap)).toBe(true);
      expect(can({ role: 'MANAGER' }, cap)).toBe(true);
      expect(can({ role: 'TECHNICIAN' }, cap)).toBe(false);
      expect(can({ role: 'VIEWER' }, cap)).toBe(false);
    }
  });

  it('denies everything without a user', () => {
    expect(can(null, 'manageAssets')).toBe(false);
  });
});

describe('formatting', () => {
  it('formats ISO dates without shifting the day across time zones', () => {
    expect(formatDate('2026-01-31')).toMatch(/31/);
    expect(formatDate(undefined)).toBe('—');
  });

  it('adds days across month and year boundaries', () => {
    expect(addDays('2026-12-30', 3)).toBe('2027-01-02');
    expect(addDays('2028-02-28', 1)).toBe('2028-02-29');
  });

  it('describes recurrence in plain words', () => {
    expect(frequencyLabel('DAILY', 1)).toBe('Every day');
    expect(frequencyLabel('WEEKLY', 2)).toBe('Every 2 weeks');
    expect(frequencyLabel('MONTHLY', 3)).toBe('Every 3 months');
    expect(frequencyLabel('CUSTOM_DAYS', 10)).toBe('Every 10 days');
  });

  it('humanises enum values and audit actions', () => {
    expect(humanize('IN_PROGRESS')).toBe('In progress');
    expect(describeAction('WORK_ORDER_RETURNED')).toBe('Returned for correction');
    expect(describeAction('SOMETHING_NEW')).toBe('Something new');
  });

  it('builds query strings, skipping empty values and repeating arrays', () => {
    expect(buildQuery({ a: 'x', b: undefined, c: '', s: ['OPEN', 'ASSIGNED'], n: 0 })).toBe('?a=x&s=OPEN&s=ASSIGNED&n=0');
    expect(buildQuery({})).toBe('');
  });
});
