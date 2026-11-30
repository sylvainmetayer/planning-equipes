// The entry side of the "Compétences" screen: one appreciation level per
// animateur and typologie, typed with the keys 0-3 or cycled with a click.
// Pure functions, so the moves — a key, a cycle, a save body — are tested
// without rendering; the component only wires them to the DOM.
//
// The cells are held apart from the roster they were read from: the roster is
// what the server says, the cells are what the user is about to say. An
// animateur whose cells differ from their fiche is "modified", and only those
// are sent back — each with their whole map, since a save replaces the
// animateur's appreciations in full, exactly as the fiche form does.

import { AccesGrille, CelluleCollee, blockRows, planCollage } from '../../core/grille-saisie';
import { COMPETENCE_LEVELS } from '../../core/niveau-competence';
import { correspondAuFiltre, normaliserPourFiltre } from '../../core/text-filter';
import { Animateur, NiveauCompetence, SaisieAnimateurCompetences } from '../../core/models';

/** A cell's address: the animateur row, and the typologie column. */
export interface CompetenceAddress {
  animateurId: string;
  typologieId: string;
}

/** `animateurId` → `typologieId` → level, `null` for no appreciation. */
export type CellulesCompetences = Map<string, Map<string, NiveauCompetence | null>>;

export function cellKey(animateurId: string, typologieId: string): string {
  return `${animateurId}#${typologieId}`;
}

/**
 * The cells as the roster reports them — the starting point, and the
 * reference a change is measured against. Every typologie of the referential
 * gets a cell, shown or not: a save sends the whole row.
 */
export function cellsFrom(
  animateurs: readonly Animateur[],
  typologieIds: readonly string[],
): CellulesCompetences {
  const cells: CellulesCompetences = new Map();
  for (const animateur of animateurs) {
    const row = new Map<string, NiveauCompetence | null>();
    for (const typologieId of typologieIds) {
      row.set(typologieId, animateur.competences?.[typologieId] ?? null);
    }
    cells.set(animateur.id, row);
  }
  return cells;
}

/** The level of one cell, `null` when the animateur has no appreciation there. */
export function levelAt(
  cells: CellulesCompetences,
  adresse: CompetenceAddress,
): NiveauCompetence | null {
  return cells.get(adresse.animateurId)?.get(adresse.typologieId) ?? null;
}

/** A copy of `cells` with one cell changed; the map is never mutated, so a signal holding it notifies. */
export function writeCell(
  cells: CellulesCompetences,
  adresse: CompetenceAddress,
  niveau: NiveauCompetence | null,
): CellulesCompetences {
  const copy = new Map(cells);
  const row = new Map(copy.get(adresse.animateurId) ?? []);
  row.set(adresse.typologieId, niveau);
  copy.set(adresse.animateurId, row);
  return copy;
}

/** Whether one cell differs from the reference. */
export function isCellModified(
  cells: CellulesCompetences,
  reference: CellulesCompetences,
  adresse: CompetenceAddress,
): boolean {
  return levelAt(cells, adresse) !== levelAt(reference, adresse);
}

/** The animateurs whose cells differ from the roster's — the ones a save sends. */
export function modifiedAnimateurs(
  cells: CellulesCompetences,
  reference: CellulesCompetences,
): string[] {
  const modified: string[] = [];
  for (const [animateurId, row] of cells) {
    const origin = reference.get(animateurId);
    if (!origin) {
      modified.push(animateurId);
      continue;
    }
    for (const [typologieId, niveau] of row) {
      if ((origin.get(typologieId) ?? null) !== niveau) {
        modified.push(animateurId);
        break;
      }
    }
  }
  return modified;
}

/**
 * The body of the save: every appreciation of every modified animateur, as
 * the map the server replaces the fiche's with — a cell at `null` is simply
 * not in it.
 */
export function saisie(
  cells: CellulesCompetences,
  animateurIds: readonly string[],
  changedById: ReadonlyMap<string, string | null> = new Map(),
): SaisieAnimateurCompetences[] {
  return animateurIds.map((animateurId) => {
    const competences: Record<string, NiveauCompetence> = {};
    for (const [typologieId, niveau] of cells.get(animateurId) ?? []) {
      if (niveau !== null) {
        competences[typologieId] = niveau;
      }
    }
    return { animateurId, modifieLe: changedById.get(animateurId) ?? null, competences };
  });
}

/**
 * What a key means in a cell: `0`, Backspace and Delete clear it, `1` to `3`
 * set the level in the order of {@link COMPETENCE_LEVELS}; anything else is not a
 * value, and `undefined` says so.
 */
export function levelForKey(key: string): NiveauCompetence | null | undefined {
  if (key === '0' || key === 'Backspace' || key === 'Delete') {
    return null;
  }
  const index = ['1', '2', '3'].indexOf(key);
  return index < 0 ? undefined : COMPETENCE_LEVELS[index];
}

/** A click cycles through the levels: empty, beginner, autonomous, referent, then empty again. */
export function nextLevel(current: NiveauCompetence | null): NiveauCompetence | null {
  if (current === null) {
    return COMPETENCE_LEVELS[0];
  }
  const index = COMPETENCE_LEVELS.indexOf(current);
  return index < 0 || index === COMPETENCE_LEVELS.length - 1 ? null : COMPETENCE_LEVELS[index + 1];
}

/**
 * Where an arrow, Enter, Home or End moves from `current`, or `null` when the
 * key means nothing here. Enter goes down, the way a spreadsheet does, so a
 * column is typed top to bottom without reaching for the mouse.
 */
export function moveFrom(
  key: string,
  current: CompetenceAddress,
  animateurIds: readonly string[],
  typologieIds: readonly string[],
): CompetenceAddress | null {
  const row = animateurIds.indexOf(current.animateurId);
  const column = typologieIds.indexOf(current.typologieId);
  if (row < 0 || column < 0) {
    return null;
  }
  let targetRow = row;
  let targetColumn = column;
  switch (key) {
    case 'ArrowDown':
    case 'Enter':
      targetRow = Math.min(row + 1, animateurIds.length - 1);
      break;
    case 'ArrowUp':
      targetRow = Math.max(row - 1, 0);
      break;
    case 'ArrowRight':
      targetColumn = Math.min(column + 1, typologieIds.length - 1);
      break;
    case 'ArrowLeft':
      targetColumn = Math.max(column - 1, 0);
      break;
    case 'Home':
      targetColumn = 0;
      break;
    case 'End':
      targetColumn = typologieIds.length - 1;
      break;
    default:
      return null;
  }
  return { animateurId: animateurIds[targetRow], typologieId: typologieIds[targetColumn] };
}

/** The rows the quick filter keeps: id, prénom and nom, every term matched somewhere. */
export function filterAnimateurs(animateurs: readonly Animateur[], query: string): Animateur[] {
  return animateurs.filter((animateur) =>
    correspondAuFiltre(query, [animateur.id, animateur.prenom, animateur.nom]),
  );
}

/**
 * The typologies chosen in `?typologies=a,b`, kept to the ones the referential
 * has: an obsolete link degrades to fewer columns, never to an error, and an
 * empty choice means every column.
 */
export function readTypologiesParam(param: string | null, known: readonly string[]): string[] {
  if (!param) {
    return [];
  }
  const wanted = new Set(param.split(',').map((id) => id.trim()));
  return known.filter((id) => wanted.has(id));
}

/**
 * The cells after a reload: the roster's, except for the rows in `kept`,
 * which keep what was typed — a row the server refused (stale, and the user
 * chose neither to reload nor to overwrite; or rejected) is still the user's.
 */
export function keepLocalRows(
  reference: CellulesCompetences,
  cells: CellulesCompetences,
  kept: ReadonlySet<string>,
): CellulesCompetences {
  if (kept.size === 0) {
    return reference;
  }
  const merged = new Map(reference);
  for (const animateurId of kept) {
    const local = cells.get(animateurId);
    if (local) {
      merged.set(animateurId, local);
    }
  }
  return merged;
}

/**
 * How the grid reads and writes one cell, for the shared moves of repetitive
 * entry. Every cell holds a value — a level, or no appreciation — so there is
 * never nothing to copy.
 */
export const accesGrilleCompetences: AccesGrille<CellulesCompetences, NiveauCompetence | null> = {
  read: (cells, animateurId, typologieId) => levelAt(cells, { animateurId, typologieId }),
  write: (cells, animateurId, typologieId, niveau) =>
    writeCell(cells, { animateurId, typologieId }, niveau),
};

/**
 * A level as a spreadsheet writes it, for a pasted block: the key a cell
 * takes (0 to 3), the letter the grid prints, or the word — accents and case
 * aside. An empty cell, 0 or a dash is no appreciation; anything else is not
 * a level, and `undefined` says so.
 */
export function levelFromText(text: string): NiveauCompetence | null | undefined {
  const valeur = normaliserPourFiltre(text.trim());
  if (valeur === '' || valeur === '0' || valeur === '-' || valeur === '—') {
    return null;
  }
  // A ticked cell — « x », « oui », a check mark — says « knows it », not how well: autonomous.
  const niveaux: Record<string, NiveauCompetence> = {
    x: 'AUTONOME',
    oui: 'AUTONOME',
    yes: 'AUTONOME',
    '✓': 'AUTONOME',
    '✔': 'AUTONOME',
    '1': 'DEBUTANT',
    d: 'DEBUTANT',
    debutant: 'DEBUTANT',
    beginner: 'DEBUTANT',
    '2': 'AUTONOME',
    a: 'AUTONOME',
    autonome: 'AUTONOME',
    independent: 'AUTONOME',
    '3': 'REFERENT',
    r: 'REFERENT',
    referent: 'REFERENT',
    lead: 'REFERENT',
  };
  return niveaux[valeur];
}

/**
 * The animateur a pasted cell names: an e-mail, « Prénom Nom » or « Nom
 * Prénom », accents, case and spacing aside; `undefined` when it names nobody
 * or more than one person.
 */
function personIndex(
  animateurs: readonly Pick<Animateur, 'id' | 'prenom' | 'nom' | 'email'>[],
): (text: string) => string | undefined {
  const cle = (text: string) => normaliserPourFiltre(text).replace(/\s+/g, ' ').trim();
  const index = new Map<string, string | null>();
  const add = (key: string, id: string) => {
    if (key !== '') {
      index.set(key, index.has(key) && index.get(key) !== id ? null : id);
    }
  };
  for (const animateur of animateurs) {
    add(cle(animateur.email ?? ''), animateur.id);
    add(cle(`${animateur.prenom} ${animateur.nom}`), animateur.id);
    add(cle(`${animateur.nom} ${animateur.prenom}`), animateur.id);
  }
  return (text) => index.get(cle(text)) ?? undefined;
}

/** A paste laid row by row on the person its first column names. */
export interface CollageParPersonne {
  cellules: CelluleCollee<NiveauCompetence | null>[];
  horsGrille: number;
  illisibles: string[];
  /** First cells naming nobody known: their line is left out. */
  inconnus: string[];
}

/**
 * A pasted block whose first column names people (names or e-mails): each
 * line goes to the person it names, whatever the order of the grid — a
 * workbook sorted otherwise must not put levels on the wrong people. The
 * levels are laid from `colonneId` over the displayed typologies. `null` when
 * no first cell names anybody: the block is positional, as before.
 */
export function planPasteByPerson(
  cells: CellulesCompetences,
  text: string,
  colonneId: string,
  typologieIds: readonly string[],
  animateurs: readonly Pick<Animateur, 'id' | 'prenom' | 'nom' | 'email'>[],
): CollageParPersonne | null {
  const personne = personIndex(animateurs);
  const lignes = blockRows(text);
  if (!lignes.some((ligne) => personne(ligne[0]) !== undefined)) {
    return null;
  }
  const plan: CollageParPersonne = { cellules: [], horsGrille: 0, illisibles: [], inconnus: [] };
  for (const [premiere, ...niveaux] of lignes) {
    const animateurId = personne(premiere);
    if (animateurId === undefined) {
      plan.inconnus.push(premiere);
      continue;
    }
    const ligne = planCollage(
      cells,
      niveaux.join('\t'),
      { ligneId: animateurId, colonneId },
      [animateurId],
      typologieIds,
      levelFromText,
      accesGrilleCompetences,
    );
    plan.cellules.push(...ligne.cellules);
    plan.horsGrille += ligne.horsGrille;
    plan.illisibles.push(...ligne.illisibles);
  }
  return plan;
}

/**
 * The wishes as they stand once the toggled ones are applied: the roster's,
 * except for the rows the user changed on screen.
 */
export function wishesOf(
  animateur: Pick<Animateur, 'id' | 'souhaits'>,
  toggled: ReadonlyMap<string, ReadonlySet<string>>,
): ReadonlySet<string> {
  return toggled.get(animateur.id) ?? new Set(animateur.souhaits ?? []);
}

/** The rows whose wishes, as toggled, differ from the roster's. */
export function modifiedWishes(
  animateurs: readonly Pick<Animateur, 'id' | 'souhaits'>[],
  toggled: ReadonlyMap<string, ReadonlySet<string>>,
): string[] {
  return animateurs
    .filter((animateur) => {
      const local = toggled.get(animateur.id);
      if (!local) {
        return false;
      }
      const stored = new Set(animateur.souhaits ?? []);
      return local.size !== stored.size || [...local].some((id) => !stored.has(id));
    })
    .map((animateur) => animateur.id);
}
