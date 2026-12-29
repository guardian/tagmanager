const { test, expect } = require('@playwright/test');
const { openApp } = require('./stubApp');

const tag = {
  id: 1,
  type: 'Topic',
  internalName: 'Test topic',
  externalName: 'Test topic',
  comparableValue: 'test topic',
  slug: 'test-topic',
  path: 'news/test-topic',
  section: 10,
  keywordType: 'OTHER',
  hidden: false,
  legallySensitive: false,
  isMicrosite: false,
  parents: [],
  externalReferences: [],
};

const section = { id: 10, name: 'News', path: 'news', wordsForUrl: 'news', isMicrosite: false };

const editor = {
  permissions: { tag_edit: true },
  permittedTagTypes: ['Topic'],
  tagTypes: ['Topic'],
};

const viewer = { ...editor, permissions: { tag_edit: false } };

function api(pathname, request) {
  if (pathname === '/api/tags') return { tags: [tag], count: 1 };
  if (pathname === '/api/tag/1') {
    return request.method() === 'PUT' ? request.postDataJSON() : tag;
  }
  if (pathname === '/api/sections') return [section];
}

const externalName = page => page.locator('.tag-edit__name > input');
const saveButton = page => page.locator('.save__button');

test('a user can search for a tag and open it', async ({ page }) => {
  await openApp(page, '/', { config: editor, api });

  const search = page.waitForRequest(request => request.url().includes('q=Test'));
  await page.locator('.tag-search__input').fill('Test');
  await search;
  await page.getByRole('link', { name: /Test topic/ }).click();

  await expect(page).toHaveURL(/\/tag\/1$/);
  await expect(externalName(page)).toHaveValue('Test topic');
});

test('saving an edit sends the whole tag with the change', async ({ page }) => {
  await openApp(page, '/tag/1', { config: editor, api });
  await expect(saveButton(page)).toBeHidden();

  await externalName(page).fill('Renamed topic');
  const save = page.waitForRequest(request => request.method() === 'PUT');
  await saveButton(page).click();

  expect((await save).postDataJSON()).toEqual({
    ...tag,
    externalName: 'Renamed topic',
    internalName: 'Renamed topic',
    comparableValue: 'renamed topic',
  });
  await expect(saveButton(page)).toBeHidden();
});

test('a user without edit permission sees a read-only tag', async ({ page }) => {
  await openApp(page, '/tag/1', { config: viewer, api });

  await expect(page.getByText('You do not have permission to edit this tag')).toBeVisible();
  await expect(externalName(page)).toBeDisabled();
  await expect(saveButton(page)).toBeHidden();
});
