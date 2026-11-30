import { describe, expect, it } from 'vitest';
import { phraseChampsManquants } from './required-fields';

describe('phraseChampsManquants', () => {
  it('names the missing fields in the order of the form', () => {
    expect(
      phraseChampsManquants([
        { libelle: 'Prénom', manquant: true, nom: 'prenom' },
        { libelle: 'Nom', manquant: false, nom: 'nom' },
        { libelle: 'Date de naissance', manquant: true, nom: 'dateNaissance' },
      ]),
    ).toBe('À compléter : Prénom, Date de naissance.');
  });

  it('says nothing once every field is filled', () => {
    expect(phraseChampsManquants([{ libelle: 'Nom', manquant: false, nom: 'nom' }])).toBeNull();
  });
});
