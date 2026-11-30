// The columns of a stand's hours as the server's openings report lays them —
// one per créneau, or per tranche of one — and the body that writes a stand's
// row of them (`PUT /api/ouvertures-stands/grille`). What is left of the
// retired « Horaires des stands » grid: the guided creation of a stand
// (`stand-creation-dialog.ts`) reads its columns and writes its hours here.
//
// A column is a créneau, or a tranche of it: the server cuts a créneau
// wherever a stand's windows draw a boundary inside it (4 people from 14:00
// to 19:00 then 2 until 20:00 gives 14-19 and 19-20). A column is identified
// by its créneau and its bounds, never by a rank.

import { formatHeure } from '../../core/time-of-day';
import { RapportOuvertures, SaisieStandGrille } from '../../core/models';

/** One column of the grid: a tranche of a créneau, under the day it belongs to. */
export interface ColonneGrille {
  date: string;
  creneauId: number;
  /** `creneauId@HH:mm-HH:mm`: the créneau and the column's bounds inside it. */
  colonneId: string;
  heureDebut: string;
  heureFin: string;
  /** Rank of the column within its day, for the header's own row. */
  rang: number;
}

/** `standId` → `colonneId` → headcount, `null` for closed. */
export type Cellules = Map<string, Map<string, number | null>>;

/** The column's identity: its créneau and its bounds, hours in `HH:mm`. */
export function colonneId(creneauId: number, heureDebut: string, heureFin: string): string {
  return `${creneauId}@${formatHeure(heureDebut)}-${formatHeure(heureFin)}`;
}

/** The columns in display order: day after day, each day's columns in the order the report gives. */
export function colonnes(rapport: RapportOuvertures): ColonneGrille[] {
  return rapport.jours.flatMap((jour) =>
    jour.creneaux.map((creneau, rang) => ({
      date: jour.date,
      creneauId: creneau.id,
      colonneId: colonneId(creneau.id, creneau.heureDebut, creneau.heureFin),
      heureDebut: creneau.heureDebut,
      heureFin: creneau.heureFin,
      rang,
    })),
  );
}

/** What travels with a save besides the cells. */
export interface OptionsSaisie {
  /** The stamps the grid read, sent back as preconditions (issue #362). */
  modifieLeParStand?: ReadonlyMap<string, string | null>;
}

/**
 * The body of the save: every cell of every modified stand, each with its
 * column's bounds so a column the screen cut itself writes a window at
 * those bounds.
 */
export function saisie(
  cellules: Cellules,
  standIds: readonly string[],
  colonnesGrille: readonly ColonneGrille[],
  options: OptionsSaisie = {},
): SaisieStandGrille[] {
  return standIds.map((standId) => {
    const ligne = cellules.get(standId) ?? new Map<string, number | null>();
    return {
      standId,
      modifieLe: options.modifieLeParStand?.get(standId) ?? null,
      cellules: colonnesGrille
        .filter((colonne) => ligne.has(colonne.colonneId))
        .map((colonne) => ({
          creneauId: colonne.creneauId,
          heureDebut: formatHeure(colonne.heureDebut),
          heureFin: formatHeure(colonne.heureFin),
          effectif: ligne.get(colonne.colonneId) ?? null,
        })),
      aplatir: false,
    };
  });
}

/**
 * `10:00`-`12:00` → `10-12`; `20:00`-`00:00` → `20-00`; a half hour keeps its
 * minutes: `13:30-14`.
 *
 * The API sends a time as `HH:mm:ss`, so the seconds go first: testing the
 * whole wire form for a trailing `:00` matched *every* hour and turned
 * `13:30-14:30` into `13-14`, giving two neighbouring columns the same label.
 */
export function libelleColonne(colonne: ColonneGrille): string {
  const court = (heure: string) => {
    const hhmm = formatHeure(heure);
    return hhmm.endsWith(':00') ? hhmm.slice(0, 2) : hhmm;
  };
  return `${court(colonne.heureDebut)}-${court(colonne.heureFin)}`;
}
