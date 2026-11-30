import { describe, expect, it } from 'vitest';
import { ApiError } from '../../core/api.service';
import { codeRefusal } from './espace-code-refus';

describe('codeRefusal', () => {
  it('words a known code itself rather than showing the server sentence', () => {
    const refus = new ApiError(400, 'invalid', 'Code incorrect.', 'ESPACE_CODE_INCORRECT');
    expect(codeRefusal(refus)).toBe('Code incorrect : vérifiez les six chiffres reçus.');
  });

  it('keeps the message of anything it does not know', () => {
    expect(codeRefusal(new ApiError(400, 'invalid', 'Autre refus.', 'AUTRE'))).toBe('Autre refus.');
    expect(codeRefusal(new Error('Réseau coupé'))).toBe('Réseau coupé');
  });
});
