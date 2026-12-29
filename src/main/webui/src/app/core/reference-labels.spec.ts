import { describe, expect, it } from 'vitest';
import { Animateur, Emplacement, PosteAffectation, Stand } from './models';
import {
  animateurName,
  animateurNames,
  creneauName,
  distinctNames,
  emplacementNames,
  everyAnimateur,
  labelOf,
  labelsOf,
  standNames,
} from './reference-labels';

describe('reference labels', () => {
  it('names a timeslot by its day and its hours, never with the seconds the API sends', () => {
    expect(creneauName({ date: '2026-07-14', heureDebut: '18:00:00', heureFin: '22:00:00' })).toBe(
      '2026-07-14 18:00–22:00',
    );
  });

  it('names a stand by its nom and falls back to the id when unknown', () => {
    const noms = standNames([{ id: 'S1', nom: 'Bourse aux jeux' } as Stand]);
    expect(labelOf(noms, 'S1')).toBe('Bourse aux jeux');
    expect(labelOf(noms, 'S9')).toBe('S9');
  });

  it('keeps the id of a row whose name is blank rather than printing nothing', () => {
    const noms = standNames([{ id: 'S1', nom: '  ' } as Stand]);
    expect(labelOf(noms, 'S1')).toBe('S1');
  });

  it('names an emplacement by its nom', () => {
    const noms = emplacementNames([{ id: 'L1', nom: 'Kiosque' } as Emplacement]);
    expect(labelsOf(noms, ['L1', 'L2'])).toEqual(['Kiosque', 'L2']);
  });

  it('names an animateur « Prénom Nom », trimmed when one half is missing', () => {
    expect(animateurName({ prenom: 'Alice', nom: 'Martin' })).toBe('Alice Martin');
    expect(animateurName({ prenom: '', nom: 'Martin' })).toBe('Martin');
    const noms = animateurNames([
      { id: 'A1', prenom: 'Alice', nom: 'Martin' } as Animateur,
      { id: 'A2', prenom: '', nom: '' } as Animateur,
    ]);
    expect(labelsOf(noms, ['A1', 'A2', 'A3'])).toEqual(['Alice Martin', 'A2', 'A3']);
  });

  it('gives every line of a grid a name that tells two people apart', () => {
    const alice = { id: 'A1', prenom: 'Alice', nom: 'Martin' } as Animateur;
    const homonym = { id: 'A2', prenom: 'Alice', nom: 'Martin' } as Animateur;
    const unnamed = { id: 'A3', prenom: '', nom: '' } as Animateur;
    const seats = [{ animateur: homonym }, { animateur: alice }, {}] as PosteAffectation[];

    const lines = everyAnimateur(seats, [alice, unnamed]);

    expect(lines.map((line) => line.id)).toEqual(['A1', 'A3', 'A2']);
    expect(Array.from(distinctNames(lines).values())).toEqual([
      'Alice Martin (A1)',
      'A3',
      'Alice Martin (A2)',
    ]);
  });
});
