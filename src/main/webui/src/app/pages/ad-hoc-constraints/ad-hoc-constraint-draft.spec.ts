// The manual adjustment's draft: what the storage hands back is only poured
// into the form when it has the form's shape and names the adjustment opened.

import { describe, expect, it } from 'vitest';
import { ContrainteDraft, readContrainteDraft } from './ad-hoc-constraint-form-dialog';

const DRAFT: ContrainteDraft = {
  id: 'C3',
  type: 'INCOMPATIBILITE',
  creneauId: 12,
  standId: '',
  raison: 'Longue explication en cours de frappe',
  animateurIds: ['A1', 'A2'],
  modifieLe: '2026-09-06T10:00:00Z',
};

describe('readContrainteDraft', () => {
  it('takes back a draft of the adjustment opened, or of a new one', () => {
    expect(readContrainteDraft(DRAFT, 'C3')).toEqual(DRAFT);
    expect(readContrainteDraft({ ...DRAFT, id: '', creneauId: '' }, null)).not.toBeNull();
  });

  it('refuses another adjustment, an unknown type or a malformed entry', () => {
    expect(readContrainteDraft(DRAFT, 'C4')).toBeNull();
    expect(readContrainteDraft({ ...DRAFT, type: 'AFFECTATION_FORCEE' }, 'C3')).toBeNull();
    expect(readContrainteDraft({ ...DRAFT, animateurIds: [1] }, 'C3')).toBeNull();
    expect(readContrainteDraft('texte', 'C3')).toBeNull();
  });
});
