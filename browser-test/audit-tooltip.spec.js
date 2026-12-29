const { test, expect } = require('@playwright/test');
const { openApp } = require('./stubApp');

const internalName = 'Fish <and> chips';
const externalName = '<b>Bold</b> name';

const tagAudit = {
  operation: 'updated',
  date: 1700000000000,
  user: 'someone@example.com',
  description: 'updated',
  tagSummary: { tagId: 1, internalName, externalName },
};

function api(pathname) {
  if (pathname.startsWith('/api/audit/tag/operation/')) return [tagAudit];
}

test('audit tooltip shows each field exactly as typed', async ({ page }) => {
  await openApp(page, '/audit', { api });
  await page.locator('.audit__results .taglist__results-info').hover();

  // innerText is the text as laid out on screen, including line breaks
  const shownText = await page.getByRole('tooltip').innerText();
  // The values are not altered or stripped: they should appear exactly as typed
  const unchangedText = `tagId: 1\ninternalName: ${internalName}\nexternalName: ${externalName}`;

  expect(shownText).toBe(unchangedText);
});
