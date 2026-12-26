import { describe, expect, it } from 'vitest';
import { LigneEtat } from './accueil';
import { estTerminee, etapeAffichee, etapeCourante, lirePassees, voisines } from './pas-a-pas';

function ligne(id: string, statut: LigneEtat['statut']): LigneEtat {
  return { id, titre: id, statut, detail: '' };
}

const lignes = [
  ligne('referentiels', 'FAIT'),
  ligne('phase', 'INFO'),
  ligne('collecte', 'ATTENTION'),
  ligne('besoin', 'A_FAIRE'),
];

describe('pas à pas', () => {
  it('reads « fait » and « pour information » as behind, the rest as still to do', () => {
    expect(lignes.map(estTerminee)).toEqual([true, true, false, false]);
  });

  it('resumes on the first step neither done nor left aside', () => {
    expect(etapeCourante(lignes, new Set())?.id).toBe('collecte');
    expect(etapeCourante(lignes, new Set(['collecte']))?.id).toBe('besoin');
    expect(etapeCourante(lignes, new Set(['collecte', 'besoin']))).toBeNull();
  });

  it('shows the step the address names, else the one to resume on, else the first', () => {
    expect(etapeAffichee(lignes, 'phase', new Set())?.id).toBe('phase');
    expect(etapeAffichee(lignes, 'inconnue', new Set())?.id).toBe('collecte');
    expect(etapeAffichee(lignes, null, new Set(['collecte', 'besoin']))?.id).toBe('referentiels');
    expect(etapeAffichee([], null, new Set())).toBeNull();
  });

  it('gives the neighbours, none before the first nor after the last', () => {
    expect(voisines(lignes, 'referentiels')).toEqual({ precedente: null, suivante: lignes[1] });
    expect(voisines(lignes, 'besoin')).toEqual({ precedente: lignes[2], suivante: null });
  });

  it('reads back what was stored, and nothing from a broken value', () => {
    const storage = (value: string | null) => ({ getItem: () => value });
    expect([...lirePassees(storage('["foire","phase"]'), 'k')]).toEqual(['foire', 'phase']);
    expect(lirePassees(storage('pas du json'), 'k').size).toBe(0);
    expect(lirePassees(storage('{"a":1}'), 'k').size).toBe(0);
    expect(lirePassees(null, 'k').size).toBe(0);
  });
});
