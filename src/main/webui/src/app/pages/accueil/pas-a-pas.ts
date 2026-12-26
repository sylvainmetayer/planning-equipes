// The « pas à pas » of the home screen: the checklist read one step at a time.
// It adds no state of its own about the edition — which step is current comes
// from the lines the server already judged — only the order to walk them in and
// the steps this browser was told to leave aside. Pure functions, plus the two
// storage helpers, so the page stays an orchestration.

import { LigneEtat } from './accueil';

/** The steps that never hold the next one back: offered, not required. */
export const ETAPES_FACULTATIVES: readonly string[] = ['phase', 'foire'];

/** Where the steps left aside are kept: a per-edition list of line ids, nothing nominative. */
export const ETAPES_PASSEES_STORAGE_KEY = 'planning-equipes.accueil.etapesPassees';

/** A step the data says is behind: done, or only worth reading. */
export function estTerminee(ligne: LigneEtat): boolean {
  return ligne.statut === 'FAIT' || ligne.statut === 'INFO';
}

/** The step to resume on: the first one neither done nor left aside; `null` when none is left. */
export function etapeCourante(
  lignes: readonly LigneEtat[],
  passees: ReadonlySet<string>,
): LigneEtat | null {
  return lignes.find((ligne) => !estTerminee(ligne) && !passees.has(ligne.id)) ?? null;
}

/** The step the address names, else the one to resume on, else the first (all done: read again from the start). */
export function etapeAffichee(
  lignes: readonly LigneEtat[],
  demandee: string | null,
  passees: ReadonlySet<string>,
): LigneEtat | null {
  return (
    lignes.find((ligne) => ligne.id === demandee) ??
    etapeCourante(lignes, passees) ??
    lignes[0] ??
    null
  );
}

/** The neighbours of a step, in the order of the cycle. */
export function voisines(
  lignes: readonly LigneEtat[],
  id: string,
): { precedente: LigneEtat | null; suivante: LigneEtat | null } {
  const rang = lignes.findIndex((ligne) => ligne.id === id);
  return {
    precedente: rang > 0 ? lignes[rang - 1] : null,
    suivante: rang >= 0 && rang < lignes.length - 1 ? lignes[rang + 1] : null,
  };
}

/** What was left aside, read back; anything unreadable reads as nothing left aside. */
export function lirePassees(storage: Pick<Storage, 'getItem'> | null, key: string): Set<string> {
  try {
    const brut: unknown = JSON.parse(storage?.getItem(key) ?? '[]');
    return new Set(Array.isArray(brut) ? brut.filter((id) => typeof id === 'string') : []);
  } catch {
    return new Set();
  }
}

/** Writes it, ignoring a storage that refuses (private mode, quota): the step is still left aside until the page reloads. */
export function ecrirePassees(
  storage: Pick<Storage, 'setItem'> | null,
  key: string,
  passees: ReadonlySet<string>,
): void {
  try {
    storage?.setItem(key, JSON.stringify([...passees]));
  } catch {
    // Nothing to do.
  }
}
