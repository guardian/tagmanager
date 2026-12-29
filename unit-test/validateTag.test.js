import { expect, test } from 'vitest';
import { validateTag } from '../public/util/validateTag';

test('a topic cannot be saved without a section and keyword type', () => {
  const topic = {
    type: 'Topic',
    internalName: 'Test topic',
    externalName: 'Test topic',
    comparableValue: 'test topic',
    slug: 'test-topic',
    hidden: false,
    legallySensitive: false,
  };

  expect(validateTag(topic).map(error => error.fieldName)).toEqual(['section', 'keywordType']);
});
