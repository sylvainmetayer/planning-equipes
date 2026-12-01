import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  input,
  model,
  output,
  signal,
  ViewEncapsulation,
} from '@angular/core';
import { longDayLabel } from '../../core/date-utils';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { VerrouillageStore } from '../../core/verrouillage.store';
import { Creneau, PlanningEvenement, PosteAffectation, Stand } from '../../core/models';
import { aUneAppreciationPour } from '../../shared/affectation-explanation-rules';
import { correspondAuFiltre } from '../../core/text-filter';
import { formatHeure } from '../../core/time-of-day';
import { NoPlanning } from '../../shared/no-planning';

interface AssignedEntry {
  poste: PosteAffectation;
  label: string;
}

interface StandLine {
  /** Identity of the line: two distinct stands may well share the same name. */
  standId: string;
  standNom: string;
  /** The place the stand stands on, printed under its name; null when it has none. */
  emplacementNom: string | null;
  /**
   * The window actually staffed by `entries` — the poste's effective window if
   * a partial stand closure (issue #60) narrowed it, otherwise the créneau's
   * own hours. Two segments of the same stand and créneau (one on each side
   * of a mid-créneau closure) become two separate lines, each with its own
   * window.
   */
  heureDebut: string;
  heureFin: string;
  /** One per filled seat; unfilled seats are only reflected by this being empty (see `unassignedLabel`). */
  entries: AssignedEntry[];
  /** The seats nobody holds, each a drop target of its own (issue #308). */
  postesLibres: PosteAffectation[];
  /**
   * Seats actually generated for this line — the number of `PosteAffectation`
   * it holds, filled or not — and therefore the headcount understaffing is
   * measured against.
   *
   * <p>Not `stand.effectifMin`: an opening window may name its own headcount,
   * so the seats generated are what the slot is measured against.</p>
   */
  effectifRequis: number;
}

interface SlotCard {
  creneauId: number;
  heureDebut: string;
  heureFin: string;
  stands: StandLine[];
}

interface DayCard {
  jour: number;
  /** ISO date of the day, to match a JOUR lock; null when the créneaux carry none. */
  date: string | null;
  title: string;
  slots: SlotCard[];
  /** True when any stand-line on this day has some, but fewer than effectifMin, animateurs — shown on the card header, at a glance. */
  understaffed: boolean;
  /** True when any filled seat this day lacks the administrator's appreciation for its stand — shown on the card header, at a glance. */
  appreciationMismatch: boolean;
}

/**
 * What the seat chips of the relecture bar narrow the table to: every line,
 * the lines with a seat nobody holds, or the lines a lock freezes.
 */
export type FiltreSieges = 'tous' | 'vides' | 'verrous';

/** Reads the `sieges` query param; anything unknown is every line. */
export function readFiltreSieges(value: string | null): FiltreSieges {
  return value === 'vides' || value === 'verrous' ? value : 'tous';
}

/** One column of the table: a timeslot of the day, its hours without seconds. */
export interface ColonneTableau {
  slot: SlotCard;
  /** `09:00–12:00`. */
  label: string;
}

/**
 * One cell: what a stand does in one timeslot — its lines (usually one; two
 * when a partial closure cut the timeslot in two), or none when the stand
 * does not open then, which the table says in a neutral « fermé ».
 */
export interface CelluleTableau {
  slot: SlotCard;
  lignes: StandLine[];
}

/** One row: a stand, and its cells in the columns' order. */
export interface LigneTableau {
  standId: string;
  standNom: string;
  emplacementNom: string | null;
  cellules: CelluleTableau[];
}

/** An empty seat of the « À pourvoir » row: its stand, and its hours when they are not the column's. */
export interface TrouTableau {
  posteId: string;
  standNom: string;
  /** `14:00–16:00` for a partial opening; null when the seat spans its timeslot. */
  heures: string | null;
}

/** The day as a table: stands down, timeslots across. */
export interface TableauJour {
  day: DayCard;
  colonnes: ColonneTableau[];
  lignes: LigneTableau[];
  /** « À pourvoir », pinned on top: the empty seats of the rows kept, column by column. */
  trous: TrouTableau[][];
  /** How many seats {@link trous} holds. */
  sieges: number;
}

/**
 * Pivots one day — built slot by slot — into stands × timeslots, the way the
 * day is read on a wall: one row per stand, alphabetically, a column per
 * timeslot. A row is kept when `garde` accepts one of its lines, and then
 * kept whole: the other timeslot of a stand with an empty seat is the
 * context the reader needs to fill it.
 */
export function tableauJour(day: DayCard, garde: (ligne: StandLine) => boolean): TableauJour {
  const colonnes = day.slots.map((slot) => ({
    slot,
    label: `${formatHeure(slot.heureDebut)}–${formatHeure(slot.heureFin)}`,
  }));
  const stands = new Map<string, { nom: string; emplacementNom: string | null }>();
  for (const slot of day.slots) {
    for (const ligne of slot.stands) {
      if (!stands.has(ligne.standId)) {
        stands.set(ligne.standId, { nom: ligne.standNom, emplacementNom: ligne.emplacementNom });
      }
    }
  }
  const lignes: LigneTableau[] = [];
  for (const [standId, stand] of stands) {
    const cellules = day.slots.map((slot) => ({
      slot,
      lignes: slot.stands.filter((ligne) => ligne.standId === standId),
    }));
    if (cellules.some((cellule) => cellule.lignes.some(garde))) {
      lignes.push({ standId, standNom: stand.nom, emplacementNom: stand.emplacementNom, cellules });
    }
  }
  lignes.sort(
    (gauche, droite) =>
      gauche.standNom.localeCompare(droite.standNom) ||
      gauche.standId.localeCompare(droite.standId),
  );
  // The same rows as the grid's, so the pinned line follows every filter the grid does.
  const trous = day.slots.map((slot, index) =>
    lignes.flatMap((ligne) =>
      ligne.cellules[index].lignes.flatMap((standLine) =>
        standLine.postesLibres.map((libre) => ({
          posteId: libre.id,
          standNom: ligne.standNom,
          heures:
            standLine.heureDebut !== slot.heureDebut || standLine.heureFin !== slot.heureFin
              ? `${formatHeure(standLine.heureDebut)}–${formatHeure(standLine.heureFin)}`
              : null,
        })),
      ),
    ),
  );
  const sieges = trous.reduce((total, colonne) => total + colonne.length, 0);
  return { day, colonnes, lignes, trous, sieges };
}

/**
 * The day as a table, stands × timeslots, the whole width of the screen: one
 * row per stand with its location under its name, one name per chip, the
 * seats nobody holds in red, a stand shut for a timeslot in a neutral « fermé »
 * and a partial opening as a plain window, never as an alarm.
 *
 * One rendering of the Planning page's « Par jour » axis (`pages/journee`),
 * which owns the day, the shared filters and the plan: this view draws the
 * day it is handed through the pure `buildDays()` and `tableauJour()`, and
 * keeps only its own switches — problem lines only, and the seat filter of
 * the relecture chips. It never fetches by itself.
 */
@Component({
  selector: 'app-calendar-day-vue',
  imports: [
    NoPlanning,
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatIconModule,
    MatTooltipModule,
    RouterLink,
  ],
  templateUrl: './calendar-day-vue.html',
  styleUrl: '../../../styles/calendar-day.css',
  // Global by design (AGENTS.md): loaded with the route, unscoped like the partial it was.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CalendarDayView {
  readonly planning = input<PlanningEvenement | null>(null);
  /** The day number the page selected; the first day of the plan when null. */
  readonly jour = input<number | null>(null);
  /** The page's shared filters: a text, a stand id, an animateur id — each empty when unset. */
  readonly filtre = input('');
  readonly stand = input('');
  readonly animateur = input('');
  /**
   * The stands the location and game-category filters leave, null when
   * neither is set: the page resolves them once for every rendering.
   */
  readonly standsRetenus = input<ReadonlySet<string> | null>(null);
  /** The relecture chips' filter: the lines with an empty seat, or those a lock freezes. */
  readonly sieges = model<FiltreSieges>('tous');
  /**
   * Narrows the day to the stand lines that need attention — the view state
   * this rendering owns (`problemes`). An event day holds dozens of lines of
   * which two are wrong; scrolling all of them to find those two is the actual
   * daily task this screen exists for.
   */
  readonly seulementProblemes = model(false);
  /** The seat the page's Siège panel is open on, marked on screen; null when it is closed. */
  readonly openSeatId = input<string | null>(null);
  /** A seat was clicked: the page opens its panel on it. */
  readonly seatSelected = output<string>();

  /** « Légende »: what the chips and the icons mean, folded by default. */
  protected readonly legendOpen = signal(false);

  protected readonly seatLabel = $localize`:@@calendarDay.siege.ouvrir:Ouvrir ce siège : pourquoi lui, le remplacer, le déplacer, le libérer`;

  protected readonly verrous = inject(VerrouillageStore);

  private readonly toutesLesJournees = computed<DayCard[]>(() =>
    buildDays(this.planning()?.postes ?? []),
  );

  /** The one day on screen: the day the page selected, else the first of the plan. */
  private readonly journee = computed<DayCard | null>(() => {
    const jours = this.toutesLesJournees();
    return jours.find((day) => day.jour === this.jour()) ?? jours[0] ?? null;
  });

  /** The day on screen as a table, narrowed by the page's filters and this view's own. */
  protected readonly tableau = computed<TableauJour | null>(() => {
    const day = this.journee();
    if (!day) {
      return null;
    }
    const filtre = this.filtre();
    const stand = this.stand();
    const animateur = this.animateur();
    const retenus = this.standsRetenus();
    const problemes = this.seulementProblemes();
    const sieges = this.sieges();
    const garde = (ligne: StandLine): boolean =>
      (!stand || ligne.standId === stand) &&
      (!retenus || retenus.has(ligne.standId)) &&
      (!animateur || ligne.entries.some((entry) => entry.poste.animateur?.id === animateur)) &&
      correspondAuFiltre(filtre, [ligne.standNom, ...ligne.entries.map((entry) => entry.label)]) &&
      (!problemes ||
        this.isUnderstaffed(ligne) ||
        this.hasAppreciationMismatch(ligne) ||
        ligne.entries.length === 0) &&
      (sieges !== 'vides' || ligne.postesLibres.length > 0) &&
      (sieges !== 'verrous' ||
        this.isDayLocked(day) ||
        this.verrous.isStandVerrouille(ligne.standId, day.date) ||
        ligne.entries.some((entry) => this.isPosteVerrouille(entry.poste)));
    return tableauJour(day, garde);
  });

  private readonly hote = inject<ElementRef<HTMLElement>>(ElementRef);

  /**
   * The table's one tab stop (roving tabindex, `planning-grille`'s model): the
   * name, free seat or stand the focus last reached, by key — `p|` a seat,
   * `t|` a seat of « À pourvoir », `s|` a stand. Clamped on read: a key the
   * filters dropped falls back on the first one, so the table never leaves
   * the tab order.
   */
  protected readonly navCourant = signal<string | null>(null);
  private readonly navKeys = computed(() => {
    const tableau = this.tableau();
    if (!tableau) {
      return [];
    }
    const keys = tableau.trous.flatMap((colonne) => colonne.map((trou) => `t|${trou.posteId}`));
    for (const ligne of tableau.lignes) {
      keys.push(`s|${ligne.standId}`);
      for (const cellule of ligne.cellules) {
        for (const stand of cellule.lignes) {
          keys.push(...stand.entries.map((entry) => `p|${entry.poste.id}`));
          keys.push(...stand.postesLibres.map((libre) => `p|${libre.id}`));
        }
      }
    }
    return keys;
  });
  protected readonly currentKey = computed(() => {
    const keys = this.navKeys();
    const courant = this.navCourant();
    return courant !== null && keys.includes(courant) ? courant : (keys[0] ?? null);
  });

  /** « Dupont Marie — Accueil, 10:00–12:00 »: who, where and when, not the name alone. */
  protected nomSiege(qui: string, stand: string, heures: string): string {
    return $localize`:@@calendarDay.siege.nom:${qui}:qui: — ${stand}:stand:, ${heures}:heures:`;
  }

  /**
   * The arrows inside the table: left and right along a row, up and down to
   * the same column of the next row that holds something there — else its
   * nearest column —, Home and End to the ends of a row. Enter and Space are
   * the buttons' and the links' own. Anything else travels on.
   */
  protected naviguer(event: KeyboardEvent): void {
    if (event.ctrlKey || event.metaKey || event.altKey) {
      return;
    }
    const courant = (event.target as HTMLElement | null)?.closest<HTMLElement>('[data-nav-cle]');
    if (!courant) {
      return;
    }
    const items = Array.from(
      this.hote.nativeElement.querySelectorAll<HTMLElement>('[data-nav-cle]'),
    );
    const rowOf = (item: HTMLElement): number => Number(item.dataset['navLigne']);
    const columnOf = (item: HTMLElement): number => Number(item.dataset['navColonne']);
    const ligne = rowOf(courant);
    const inRow = items.filter((item) => rowOf(item) === ligne);
    const rang = inRow.indexOf(courant);
    let focusTarget: HTMLElement | undefined;
    switch (event.key) {
      case 'ArrowRight':
        focusTarget = inRow[rang + 1];
        break;
      case 'ArrowLeft':
        focusTarget = inRow[rang - 1];
        break;
      case 'Home':
        focusTarget = inRow[0];
        break;
      case 'End':
        focusTarget = inRow[inRow.length - 1];
        break;
      case 'ArrowDown':
      case 'ArrowUp': {
        const lignes = [...new Set(items.map(rowOf))];
        const autre = lignes[lignes.indexOf(ligne) + (event.key === 'ArrowDown' ? 1 : -1)];
        const colonne = columnOf(courant);
        focusTarget = items
          .filter((item) => rowOf(item) === autre)
          .reduce<HTMLElement | undefined>(
            (meilleur, item) =>
              meilleur === undefined ||
              Math.abs(columnOf(item) - colonne) < Math.abs(columnOf(meilleur) - colonne)
                ? item
                : meilleur,
            undefined,
          );
        break;
      }
      default:
        return;
    }
    event.preventDefault();
    if (focusTarget) {
      this.navCourant.set(focusTarget.dataset['navCle'] ?? null);
      focusTarget.focus();
    }
  }

  constructor() {
    // Fire-and-forget: the padlocks are an indicator, never a reason to fail
    // the calendar the user came to read.
    void this.verrous.reload().catch(() => undefined);
  }

  /** True when the whole day is frozen by a JOUR lock on the edition. */
  protected isDayLocked(day: Pick<DayCard, 'date'>): boolean {
    return this.verrous.estJourVerrouille(day.date);
  }

  /** True when this stand-line is frozen: its stand on this day, or somebody kept on it. */
  protected isLigneVerrouillee(day: Pick<DayCard, 'date'>, stand: StandLine): boolean {
    return (
      this.verrous.isStandVerrouille(stand.standId, day.date) ||
      stand.entries.some((entry) => this.isPosteVerrouille(entry.poste))
    );
  }

  /** The seat's holder is kept on its timeslot by an animateur + créneau lock. */
  private isPosteVerrouille(poste: PosteAffectation): boolean {
    return this.verrous.isAnimateurCreneauVerrouille(poste.animateur?.id, poste.creneau?.id);
  }

  protected readonly verrouilleTooltip = $localize`:@@verrouillages.indicator:Verrouillé : ces affectations ne bougeront plus au prochain calcul`;
  protected readonly siegeLibreLabel = $localize`:@@calendarDay.siegeLibre:siège libre`;
  protected aPourvoirLabel(sieges: number): string {
    return $localize`:@@railJour.aPourvoir:À pourvoir (${sieges}:count:)`;
  }
  protected readonly fermeLabel = $localize`:@@calendarDay.ferme:fermé`;
  protected readonly ficheStandLabel = $localize`:@@calendarDay.ficheStand:Ouvrir la fiche du stand`;
  protected readonly freeSeatTooltip = $localize`:@@calendarDay.siegeLibre.ouvrir:Ouvrir ce siège : qui peut le tenir, poser un ajustement`;
  /** True for a stand-line with some, but fewer than its generated seats, animateurs — fully unassigned (0) is already flagged separately. */
  protected isUnderstaffed(stand: StandLine): boolean {
    return isStandLineUnderstaffed(stand);
  }

  protected understaffedTooltip(stand: StandLine): string {
    return $localize`:@@calendarDay.understaffed:Sous-effectif : ${stand.entries.length}:count: / ${stand.effectifRequis}:min: animateur(s) affecté(s)`;
  }

  /** `09:00` of a `09:00:00`: the table never prints seconds. */
  protected heure(time: string): string {
    return formatHeure(time);
  }

  /** True for a stand-line with at least one filled seat lacking the administrator's appreciation for it. */
  protected hasAppreciationMismatch(stand: StandLine): boolean {
    return isStandLineSansAppreciation(stand);
  }

  protected appreciationMismatchTooltip = $localize`:@@calendarDay.appreciationMismatch:Appréciation non couverte : au moins un animateur affecté n'a pas d'appréciation sur une typologie de ce stand`;

  /**
   * A seat was clicked — a name or a free seat: the page opens its Siège
   * panel, which explains it and carries every gesture on it. The panel reads
   * the plan this view was handed; nothing is fetched here.
   */
  protected openSeat(posteId: string): void {
    this.seatSelected.emit(posteId);
  }
}

/** True for a stand-line with some, but fewer than its generated seats, animateurs — fully unassigned (0) is already flagged separately. */
function isStandLineUnderstaffed(stand: StandLine): boolean {
  return stand.entries.length > 0 && stand.entries.length < stand.effectifRequis;
}

/** True for a stand-line with at least one filled seat whose animateur has no appreciation on this stand's typologies. */
function isStandLineSansAppreciation(stand: StandLine): boolean {
  return stand.entries.some(
    (entry) =>
      entry.poste.animateur &&
      entry.poste.stand &&
      !aUneAppreciationPour(entry.poste.animateur, entry.poste.stand),
  );
}

/** True when any stand-line across any créneau of `slots` has an appreciation mismatch — drives the day-card's indicator. */
function hasAppreciationMismatchIn(slots: SlotCard[]): boolean {
  return slots.some((slot) => slot.stands.some(isStandLineSansAppreciation));
}

export function buildDays(postes: PosteAffectation[]): DayCard[] {
  const days = new Map<
    number,
    { jour: number; date: string | null; creneaux: Map<number, Creneau> }
  >();
  const assignments = new Map<
    number,
    Map<
      string,
      {
        stand: Stand;
        heureDebut: string;
        heureFin: string;
        entries: AssignedEntry[];
        postesLibres: PosteAffectation[];
        sieges: number;
      }
    >
  >();

  postes.forEach((poste) => {
    const creneau = poste.creneau;
    const stand = poste.stand;
    if (!creneau || !stand) {
      return;
    }
    let day = days.get(creneau.jour);
    if (!day) {
      day = { jour: creneau.jour, date: creneau.date ?? null, creneaux: new Map() };
      days.set(creneau.jour, day);
    }
    day.creneaux.set(creneau.id, creneau);

    // A poste's own window if a partial closure (issue #60) narrowed it,
    // otherwise the créneau's full hours — two segments of the same stand
    // and créneau become two separate lines, each keyed by its own window.
    const heureDebut = poste.heureDebutEffective ?? creneau.heureDebut;
    const heureFin = poste.heureFinEffective ?? creneau.heureFin;

    let standMap = assignments.get(creneau.id);
    if (!standMap) {
      standMap = new Map();
      assignments.set(creneau.id, standMap);
    }
    const key = `${stand.id}::${heureDebut}::${heureFin}`;
    let entry = standMap.get(key);
    if (!entry) {
      entry = { stand, heureDebut, heureFin, entries: [], postesLibres: [], sieges: 0 };
      standMap.set(key, entry);
    }
    // Every poste is one seat this line has to fill, whoever ends up on it.
    entry.sieges += 1;
    if (poste.animateur) {
      const label = `${poste.animateur.prenom ?? ''} ${poste.animateur.nom ?? ''}`.trim();
      entry.entries.push({ poste, label });
    } else {
      entry.postesLibres.push(poste);
    }
  });

  return Array.from(days.values())
    .sort((left, right) => left.jour - right.jour)
    .map((day) => {
      const slots = Array.from(day.creneaux.values())
        .sort((left, right) => `${left.heureDebut}`.localeCompare(`${right.heureDebut}`))
        .map((creneau) => ({
          creneauId: creneau.id,
          heureDebut: creneau.heureDebut,
          heureFin: creneau.heureFin,
          stands: Array.from(assignments.get(creneau.id)?.values() ?? [])
            .map((entry) => ({
              standId: entry.stand.id,
              standNom: entry.stand.nom || entry.stand.id,
              emplacementNom: entry.stand.emplacement?.nom ?? null,
              heureDebut: entry.heureDebut,
              heureFin: entry.heureFin,
              entries: entry.entries,
              postesLibres: entry.postesLibres,
              effectifRequis: entry.sieges,
            }))
            .sort(
              (left, right) =>
                left.standNom.localeCompare(right.standNom) ||
                left.heureDebut.localeCompare(right.heureDebut),
            ),
        }));
      return {
        jour: day.jour,
        date: day.date,
        title: day.date
          ? $localize`:@@calendarDay.dayTitleWithDate:Jour ${day.jour}:jour: — ${longDayLabel(day.date)}:date:`
          : $localize`:@@calendarDay.dayTitle:Jour ${day.jour}:jour:`,
        slots,
        understaffed: slots.some((slot) => slot.stands.some(isStandLineUnderstaffed)),
        appreciationMismatch: hasAppreciationMismatchIn(slots),
      };
    });
}
