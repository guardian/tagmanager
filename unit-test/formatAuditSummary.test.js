import { expect, test } from 'vitest';
import { formatAuditSummary } from '../public/util/formatAuditSummary';

test('puts each tag summary field on its own line', () => {
  const logItem = { tagSummary: { tagId: 1, internalName: 'A tag' } };

  expect(formatAuditSummary(logItem)).toBe('tagId: 1\ninternalName: A tag');
});

test('formats a section summary', () => {
  const logItem = { sectionSummary: { sectionId: 2, name: 'A section' } };

  expect(formatAuditSummary(logItem)).toBe('sectionId: 2\nname: A section');
});

test('is empty when there is no summary', () => {
  expect(formatAuditSummary({})).toBe('');
});
