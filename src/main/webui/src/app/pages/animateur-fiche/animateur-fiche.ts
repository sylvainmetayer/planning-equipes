// The pure half of the fiche 360° of one animateur: how each section reads the
// payload the server assembled. No Angular beyond `$localize`, so every rule
// here is tested without rendering — and none of them computes a figure the
// server already gave: they choose, order and word.

import {
  Animateur,
  AnimateurProfile,
  LegalRegime,
  NiveauCompetence,
  ProfileAdjustment,
  ProfileSeat,
  StatutConfirmation,
  TypeContrainteAdHoc,
  TypologieItem,
} from '../../core/models';
import { parseDateKey } from '../../core/date-utils';
import { intlLocale } from '../../core/locale';
import { formatHeure } from '../../core/time-of-day';

/** Wording of a legal regime, age included — the bracket alone when the age is withheld (read-only session). */
export function regimeLabel(regime: LegalRegime): string {
  const age = regime.age;
  if (age === null) {
    switch (regime.regime) {
      case 'MOINS_DE_16':
        return $localize`:@@fiche.regime.moinsDe16.tranche:Mineur de moins de 16 ans`;
      case 'MINEUR':
        return $localize`:@@fiche.regime.mineur.tranche:Mineur de 16 à 18 ans`;
      case 'MAJEUR':
        return $localize`:@@fiche.regime.majeur.tranche:Majeur`;
    }
  }
  switch (regime.regime) {
    case 'MOINS_DE_16':
      return $localize`:@@fiche.regime.moinsDe16:Mineur de moins de 16 ans (${age}:age: ans)`;
    case 'MINEUR':
      return $localize`:@@fiche.regime.mineur:Mineur de 16 à 18 ans (${age}:age: ans)`;
    case 'MAJEUR':
      return $localize`:@@fiche.regime.majeur:Majeur (${age}:age: ans)`;
  }
}

/** True when the regime on the first event day is not the one on the last: a birthday falls during the event. */
export function regimeChanges(profile: AnimateurProfile): boolean {
  return (
    profile.regimeDebut !== null &&
    profile.regimeFin !== null &&
    profile.regimeDebut.regime !== profile.regimeFin.regime
  );
}

/** One day of the event on the availability strip. */
export interface AvailabilityDay {
  date: string;
  /** Declared off on the fiche. */
  declaredOff: boolean;
}

/**
 * The event days, each with what rules the person out on it. An adjustment
 * without a timeslot covers the whole event, and says so elsewhere: it is not
 * a mark on one day.
 */
export function availabilityStrip(profile: AnimateurProfile): AvailabilityDay[] {
  const declared = new Set(profile.animateur.joursIndisponibles ?? []);
  return profile.joursEvenement.map((date) => ({
    date,
    declaredOff: declared.has(date),
  }));
}

/** Declared off days that fall outside the event days: kept on the fiche, never read by a solve. */
export function daysOffOutsideEvent(profile: AnimateurProfile): string[] {
  const jours = new Set(profile.joursEvenement);
  return [...(profile.animateur.joursIndisponibles ?? [])]
    .filter((date) => !jours.has(date))
    .sort((left, right) => left.localeCompare(right));
}

/** One game category of the fiche: the appreciation and the wish side by side. */
export interface CompetenceRow {
  typologieId: string;
  label: string;
  niveau: NiveauCompetence | null;
  wished: boolean;
  /** Wished without any appreciation: what the solver can only honour with a quality penalty. */
  wishedNotAppreciated: boolean;
}

/**
 * Every game category the person is appreciated on or wishes, in label order —
 * the unappreciated wishes are the point of putting both lists side by side.
 */
export function competenceRows(
  animateur: Animateur,
  typologies: readonly TypologieItem[],
): CompetenceRow[] {
  const labels = new Map(typologies.map((typologie) => [typologie.id, typologie.label]));
  const competences = animateur.competences ?? {};
  const wishes = new Set(animateur.souhaits ?? []);
  const ids = new Set([...Object.keys(competences), ...wishes]);
  return [...ids]
    .map((typologieId) => {
      const niveau = competences[typologieId] ?? null;
      const wished = wishes.has(typologieId);
      return {
        typologieId,
        label: labels.get(typologieId) || typologieId,
        niveau,
        wished,
        wishedNotAppreciated: wished && niveau === null,
      };
    })
    .sort((left, right) => left.label.localeCompare(right.label));
}

export function adjustmentTypeLabel(type: TypeContrainteAdHoc): string {
  switch (type) {
    case 'INCOMPATIBILITE':
      return $localize`:@@adHoc.type.incompatibilite:Incompatibilité`;
    case 'AFFINITE':
      return $localize`:@@adHoc.type.affinite:Affinité (paire à privilégier)`;
    case 'ARRIVEE_GROUPEE':
      return $localize`:@@adHoc.type.arriveeGroupee:Arrivée groupée (covoiturage, 2 à 4 animateurs)`;
  }
}

/** Where an adjustment applies, in one line: the stand, the timeslot, or the whole event. */
export function adjustmentScope(ajustement: ProfileAdjustment): string {
  const parts: string[] = [];
  if (ajustement.standNom || ajustement.standId) {
    parts.push((ajustement.standNom || ajustement.standId) as string);
  }
  if (ajustement.date) {
    parts.push(
      `${ajustement.date} ${formatHeure(ajustement.heureDebut)}→${formatHeure(ajustement.heureFin)}`,
    );
  }
  return parts.length > 0
    ? parts.join(' · ')
    : $localize`:@@fiche.ajustement.toutEvenement:Tout l'événement`;
}

export function confirmationLabel(statut: StatutConfirmation): string {
  switch (statut) {
    case 'NON_VU':
      return $localize`:@@animateurs.confirmation.nonVu:Silencieux`;
    case 'CONFIRME':
      return $localize`:@@animateurs.confirmation.confirme:Confirmé`;
    case 'RELANCE':
      return $localize`:@@animateurs.confirmation.relance:Relancé`;
  }
}

/**
 * « En ce moment » and « Prochain poste » under the name: the seat started on
 * the server's today and not over at `heure`, and the first one the server
 * says has not started. Shortcut: a night seat ending after midnight is not
 * « en ce moment » past midnight — fine until such a seat is asked about.
 */
export function nowAndNext(
  affectations: readonly ProfileSeat[],
  aujourdhui: string | null,
  heure: string,
): string {
  const current = affectations.find(
    (seat) => seat.passe && seat.date === aujourdhui && formatHeure(seat.heureFin) > heure,
  );
  if (current) {
    const poste = seatLabel(current);
    return $localize`:@@fiche.maintenant.enCours:En ce moment : ${poste}:poste:`;
  }
  const prochain = affectations.find((seat) => !seat.passe);
  if (!prochain) {
    return '';
  }
  const poste = seatLabel(prochain);
  const date = prochain.date
    ? parseDateKey(prochain.date).toLocaleDateString(intlLocale(), {
        weekday: 'long',
        day: 'numeric',
        month: 'long',
      })
    : '';
  return $localize`:@@fiche.maintenant.prochain:Prochain siège : ${poste}:poste:, ${date}:date:`;
}

/** How many seats are still ahead, the ones already started being listed dimmed. */
export function upcomingCount(profile: AnimateurProfile): number {
  return profile.affectations.filter((seat) => !seat.passe).length;
}

/** The foldable sections of the fiche, in page order; `?section=` names one of them. */
export type FicheSection =
  | 'identite'
  | 'disponibilites'
  | 'timeline'
  | 'placements'
  | 'equite'
  | 'competences'
  | 'fragilite'
  | 'suivi';

const SECTIONS: readonly FicheSection[] = [
  'identite',
  'disponibilites',
  'timeline',
  'placements',
  'equite',
  'competences',
  'fragilite',
  'suivi',
];

/** Open on arrival: who, when, and where — the three questions a fiche is opened for. */
export const OPEN_BY_DEFAULT: readonly FicheSection[] = ['identite', 'disponibilites', 'timeline'];

/** The section a `?section=` or a `#fragment` names, or `null` for anything else. */
export function readSection(value: string | null | undefined): FicheSection | null {
  return SECTIONS.find((section) => section === value) ?? null;
}

/** The sections open on arrival: the three defaults, plus the one the address names. */
export function initialSections(named: FicheSection | null): Set<FicheSection> {
  const open = new Set<FicheSection>(OPEN_BY_DEFAULT);
  if (named) {
    open.add(named);
  }
  return open;
}

/** The person's seats on one day of the persisted plan, in time order as the server sent them. */
export function seatsOnDay(profile: AnimateurProfile, date: string): ProfileSeat[] {
  return profile.affectations.filter((seat) => seat.date === date);
}

/** « Stand 01 18:00–22:00 »: a seat in the words of the strip's panel. */
export function seatLabel(seat: {
  standNom: string | null;
  standId: string | null;
  heureDebut: string | null;
  heureFin: string | null;
}): string {
  const stand = seat.standNom || seat.standId || '';
  return `${stand} ${formatHeure(seat.heureDebut)}–${formatHeure(seat.heureFin)}`.trim();
}

/** One line of the inline competence editor: the level, and the wish. */
export interface CompetenceDraft {
  typologieId: string;
  niveau: NiveauCompetence | null;
  wished: boolean;
}

/** The editor's starting lines: every category the person is appreciated on or wishes. */
export function competenceDrafts(rows: readonly CompetenceRow[]): CompetenceDraft[] {
  return rows.map((row) => ({
    typologieId: row.typologieId,
    niveau: row.niveau,
    wished: row.wished,
  }));
}

/** What the lines say, as the fiche's two fields; a line with neither level nor wish drops out. */
export function applyCompetenceDrafts(drafts: readonly CompetenceDraft[]): {
  competences: Record<string, NiveauCompetence>;
  souhaits: string[];
} {
  const competences: Record<string, NiveauCompetence> = {};
  const souhaits: string[] = [];
  for (const draft of drafts) {
    if (draft.niveau) {
      competences[draft.typologieId] = draft.niveau;
    }
    if (draft.wished) {
      souhaits.push(draft.typologieId);
    }
  }
  return { competences, souhaits };
}

/** True when the lines no longer say what the fiche holds. */
export function competencesChanged(
  animateur: Animateur,
  drafts: readonly CompetenceDraft[],
): boolean {
  const { competences, souhaits } = applyCompetenceDrafts(drafts);
  const before = animateur.competences ?? {};
  const beforeWishes = new Set(animateur.souhaits ?? []);
  const keys = new Set([...Object.keys(before), ...Object.keys(competences)]);
  return (
    [...keys].some((key) => (before[key] ?? null) !== (competences[key] ?? null)) ||
    souhaits.length !== beforeWishes.size ||
    souhaits.some((id) => !beforeWishes.has(id))
  );
}

/** What the inline editor's lines are rebuilt from: the person, their fiche as read, and its lines. */
export interface CompetenceSource {
  animateurId: string;
  animateur: Animateur | null;
  drafts: CompetenceDraft[];
}

/** True when two sets of lines say the same thing, line for line. */
function sameDrafts(left: readonly CompetenceDraft[], right: readonly CompetenceDraft[]): boolean {
  return (
    left.length === right.length &&
    left.every(
      (line, index) =>
        line.typologieId === right[index].typologieId &&
        line.niveau === right[index].niveau &&
        line.wished === right[index].wished,
    )
  );
}

/**
 * The editor's lines after the fiche was read again: the lines as edited are
 * carried over while they hold something the fiche does not — an edit not yet
 * saved, which a reload caused by another section must not wipe —, and the
 * fiche's lines are taken otherwise: nothing was edited, the edit was just
 * saved (the fiche now says the same), or the fiche is somebody else's.
 */
export function carriedDrafts(
  source: CompetenceSource,
  previous: { source: CompetenceSource; value: CompetenceDraft[] } | undefined,
): CompetenceDraft[] {
  if (
    previous?.source.animateurId === source.animateurId &&
    source.animateur !== null &&
    !sameDrafts(previous.value, previous.source.drafts) &&
    competencesChanged(source.animateur, previous.value)
  ) {
    return previous.value;
  }
  return source.drafts;
}
