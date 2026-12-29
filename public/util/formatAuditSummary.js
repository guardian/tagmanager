export function formatAuditSummary(logItem) {
  const fields = logItem.tagSummary || logItem.sectionSummary || {};
  return Object.keys(fields).map(key => `${key}: ${fields[key]}`).join('\n');
}
