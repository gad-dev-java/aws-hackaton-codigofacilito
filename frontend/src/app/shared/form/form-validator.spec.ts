import { describe, it, expect } from 'vitest';
import fixtures from '../../../../../specs/001-formulario-guiado/contracts/validation-cases.json';
import schema from '../../../../../templates/taller-demo/v1/schema.json';
import { FormField } from '../../core/api/api.models';
import { validate } from './form-validator';

describe('shared form contract', () => {
  for (const item of fixtures.cases) {
    it(item.id, () => {
      const result = validate(schema.fields.find(f => f.id === item.fieldId) as FormField, item.rawValue);
      expect(result.valid).toBe(item.expected.valid);
      if (result.valid) expect(result.value).toBe('value' in item.expected ? item.expected.value : undefined);
      else {
        const categories: Record<string,string> = {
          INVALID_CHARACTERS:'CHARACTERS',TOO_SHORT:'LENGTH',TOO_LONG:'LENGTH',INVALID_OPTION:'CHOICE',
        };
        expect(categories[result.code!] ?? result.code).toBe('error' in item.expected ? item.expected.error : undefined);
      }
    });
  }
});
