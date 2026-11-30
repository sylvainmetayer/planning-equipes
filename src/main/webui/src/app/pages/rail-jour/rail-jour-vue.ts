import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  computed,
  inject,
  input,
  linkedSignal,
  model,
  output,
  signal,
  ViewEncapsulation,
} from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { LiveAnnouncer } from '@angular/cdk/a11y';
import {
  PlanningEvenement,
  GroupedArrivalReport,
  WalkSequenceReport,
  RapportPauses,
  TypologieItem,
} from '../../core/models';
import { correspondAuFiltre } from '../../core/text-filter';
import { typologieColorClass, typologieLabel, typologieLabels } from '../../core/typologie-colors';
import {
  RailBloc,
  RailJour,
  RailLigne,
  buildRailJours,
  compterStatuts,
  enVoies,
  pourvusParHeure,
  shiftToOpen,
} from './rail-jour';
import { RouterLink } from '@angular/router';
import { SansPlanning } from '../../shared/sans-planning';

/** Which lines the rail keeps: everyone, only the mobilisable ones, only the working ones. */
export type RailVue = 'tous' | 'libres' | 'affectes';

/** One entry of the typologie colour legend shown above the rail. */
interface RailLegendItem {
  id: string;
  label: string;
  colorClass: string;
}

/**
 * Day "rail" (issue #305): one line per animateur of the edition, time on the
 * x axis, vacations as positioned blocks. The dual of the day calendar, which
 * lists the same day stand by stand — here the gaps, the daily spans and the
 * back-to-back chains show at a glance, and so do the people not working at
 * all, which is what a day of tension needs.
 *
 * One rendering of the Journée page (`pages/journee`), which owns the day, the
 * shared filters and the data: this view reads the plan and the breaks it is
 * handed, draws them through the pure `buildRailJours()`, and only keeps what
 * is its own — which lines it shows. It never fetches by itself.
 */
@Component({
  selector: 'app-rail-jour-vue',
  imports: [
    SansPlanning,
    MatButtonModule,
    MatButtonToggleModule,
    MatCardModule,
    MatIconModule,
    NgTemplateOutlet,
    RouterLink,
  ],
  templateUrl: './rail-jour-vue.html',
  styleUrl: './rail-jour-vue.css',
  // Global by design (AGENTS.md): loaded with the route, unscoped like the partial it was.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RailJourView {
  readonly planning = input<PlanningEvenement | null>(null);
  /** Typologie referential, only used to turn ids into legend labels. */
  readonly typologies = input<TypologieItem[]>([]);
  /** The breaks of the plan; null when the request failed — the rail still draws. */
  readonly pauses = input<RapportPauses | null>(null);
  /** The tight walks of the plan; null when the request failed — the rail still draws. */
  readonly walks = input<WalkSequenceReport | null>(null);
  /** The grouped arrivals of the plan; null when the request failed — the rail still draws. */
  readonly groupedArrivals = input<GroupedArrivalReport | null>(null);
  /** The day number the page selected; the first day of the plan when null. */
  readonly jour = input<number | null>(null);
  /** The page's shared filters: a name, a stand, an animateur — each empty when unset. */
  readonly filtre = input('');
  readonly stand = input('');
  readonly animateur = input('');
  /** Which lines the rail keeps — the one piece of view state this rendering owns. */
  readonly view = model<RailVue>('tous');
  /** The seat the page's Siège panel is open on, marked on screen; null when it is closed. */
  readonly openSeatId = input<string | null>(null);
  /** A shift was clicked: the page opens the Siège panel on its seat. */
  readonly seatSelected = output<string>();

  /** « Légende »: the legend and the keyboard help, folded by default. */
  protected readonly legendeOuverte = signal(false);

  private readonly hote = inject<ElementRef<HTMLElement>>(ElementRef);

  protected readonly jours = computed<RailJour[]>(() => {
    const planning = this.planning();
    if (!planning) {
      return [];
    }
    return buildRailJours(
      planning.postes ?? [],
      planning.animateurs ?? [],
      this.pauses(),
      this.walks(),
      this.groupedArrivals(),
    );
  });

  /** Day the rail shows: the one the page selected, else the first of the plan. */
  protected readonly jourCourant = computed<RailJour | null>(() => {
    const jours = this.jours();
    return jours.find((candidat) => candidat.jour === this.jour()) ?? jours[0] ?? null;
  });

  protected readonly lignes = computed<RailLigne[]>(() => this.jourCourant()?.lignes ?? []);

  protected readonly lignesAffichees = computed<RailLigne[]>(() => {
    const view = this.view();
    const filtre = this.filtre();
    const stand = this.stand();
    const animateur = this.animateur();
    return this.lignes().filter((ligne) => {
      if (view === 'libres' && ligne.statut !== 'libre') {
        return false;
      }
      if (view === 'affectes' && ligne.statut !== 'affecte') {
        return false;
      }
      if (animateur && ligne.animateurId !== animateur) {
        return false;
      }
      if (stand && !ligne.blocs.some((bloc) => bloc.standId === stand)) {
        return false;
      }
      return correspondAuFiltre(filtre, [ligne.nom]);
    });
  });

  /**
   * « À pourvoir », pinned under the hours: the day's empty seats, read from
   * the plan the page holds — the seats the Diagnostic counts —, narrowed by
   * the stand filter, and by the animateur filter to the stands and hours that
   * person holds, as the table keeps a stand line whole around them.
   */
  protected readonly aPourvoir = computed(() => {
    const stand = this.stand();
    const animateur = this.animateur();
    const blocsDeLaPersonne = animateur
      ? (this.lignes().find((ligne) => ligne.animateurId === animateur)?.blocs ?? [])
      : null;
    return enVoies(
      (this.jourCourant()?.trous ?? []).filter(
        (trou) =>
          (!stand || trou.standId === stand) &&
          (blocsDeLaPersonne === null ||
            blocsDeLaPersonne.some(
              (bloc) =>
                bloc.standId === trou.standId &&
                bloc.heureDebut < trou.heureFin &&
                trou.heureDebut < bloc.heureFin,
            )),
      ),
    );
  });
  /** How many empty seats the line holds, every block counted by its seats. */
  private readonly sieges = computed(() =>
    this.aPourvoir().trous.reduce((total, trou) => total + trou.posteIds.length, 0),
  );
  protected readonly aPourvoirTitre = computed(
    () => $localize`:@@railJour.aPourvoir:À pourvoir (${this.sieges()}:count:)`,
  );
  /** What a screen reader reads for the line: the count, then each block. */
  protected readonly aPourvoirResume = computed(() => {
    const count = this.sieges();
    const detail = this.aPourvoir()
      .trous.map((trou) => trou.label)
      .join(' ; ');
    return $localize`:@@railJour.aPourvoir.resume:À pourvoir : ${count}:count: siège(s) vide(s) — ${detail}:detail:`;
  });

  /**
   * « Pourvus / besoin » in the foot, hour by hour: it follows the stand
   * filter and ignores the animateur one — the need of a stand does not
   * shrink to the person looked at.
   */
  protected readonly totaux = computed(() => {
    const jour = this.jourCourant();
    return jour ? pourvusParHeure(jour, this.stand()) : [];
  });
  protected readonly totauxTitre = $localize`:@@railJour.totaux:Pourvus / besoin`;

  protected readonly compteurs = computed(() => compterStatuts(this.lignes()));

  protected readonly compteursLabel = computed(() => {
    const { affectes, libres, indisponibles } = this.compteurs();
    const total = this.lignes().length;
    return $localize`:@@railJour.counters:${total}:total: animateur(s) : ${affectes}:affectes: affecté(s), ${libres}:libres: mobilisable(s), ${indisponibles}:indisponibles: indisponible(s)`;
  });

  /** Typologies actually present on the displayed day, so the legend only explains colours that are on screen. */
  protected readonly legende = computed<RailLegendItem[]>(() => {
    const labels = typologieLabels(this.typologies());
    const ids = new Set<string>();
    this.lignes().forEach((ligne) =>
      ligne.blocs.forEach((bloc) => {
        if (bloc.typologie) {
          ids.add(bloc.typologie);
        }
      }),
    );
    return Array.from(ids)
      .map((id) => ({ id, label: typologieLabel(labels, id), colorClass: typologieColorClass(id) }))
      .sort((left, right) => left.label.localeCompare(right.label));
  });

  /**
   * Background step of one line's track: the hour gridlines for a normal line,
   * nothing for a hatched one.
   *
   * An unavailable line replaces the gridlines with a 45° hatching, which an
   * hour-wide `background-size` would tile once per hour — a visible seam every
   * hour instead of one continuous pattern. And an inline style wins over any
   * stylesheet rule, so the fix has to be here rather than in the CSS.
   */
  protected fondPiste(ligne: RailLigne): string | null {
    return ligne.statut === 'indisponible' ? null : this.gridSize();
  }

  /**
   * Width of one hour of the rail, as a background-size: the gridlines are one
   * repeating background instead of one element per hour and per line — at 150
   * lines and a fifteen-hour day that would be 2 250 divs drawing nothing.
   */
  protected readonly gridSize = computed(() => {
    const jour = this.jourCourant();
    if (!jour) {
      return '100% 100%';
    }
    const heures = Math.max(1, (jour.finMinutes - jour.debutMinutes) / 60);
    return `${100 / heures}% 100%`;
  });

  /**
   * The line the grid hands the focus to (roving tabindex): one stop for the
   * whole rail on Tab, then the arrows walk the lines. Clamped on read against
   * the displayed lines — filtering out the line it pointed at would otherwise
   * leave no cell in the tab order at all.
   */
  private readonly ligneFocus = linkedSignal<number | null, number>({
    // A new day puts the focus back on its first line.
    source: this.jour,
    computation: () => 0,
  });

  /** The first line the arrows reach: « À pourvoir » (-1) while it is drawn. */
  private readonly premiereLigne = computed(() => (this.aPourvoir().trous.length > 0 ? -1 : 0));

  protected readonly ligneCourante = computed(() => {
    const lignes = this.lignesAffichees();
    if (lignes.length === 0) {
      return this.premiereLigne();
    }
    return Math.min(Math.max(this.ligneFocus(), this.premiereLigne()), lignes.length - 1);
  });

  protected readonly animateurColumnLabel = $localize`:@@railJour.column.animateur:Animateur`;

  private readonly announcer = inject(LiveAnnouncer);

  /** A shift was clicked: its Siège panel, on the page. */
  protected openSeat(bloc: RailBloc): void {
    this.seatSelected.emit(bloc.posteId);
  }
  protected readonly libreLabel = $localize`:@@railJour.statut.libre:Libre`;
  protected readonly indisponibleLabel = $localize`:@@railJour.statut.indisponible:Indisponible`;
  protected readonly chevauchementLabel = $localize`:@@railJour.chevauchement:Vacations qui se chevauchent : cet animateur est attendu à deux endroits en même temps`;

  /** Reads the `lignes` query param the page hands over at construction. */
  static readLignes(value: string | null): RailVue {
    return value === 'libres' || value === 'affectes' ? value : 'tous';
  }

  /** Keeps the roving tabindex on the line the user actually reached, mouse or keyboard. */
  protected focusLigne(index: number): void {
    this.ligneFocus.set(index);
  }

  protected naviguer(event: KeyboardEvent, index: number): void {
    // Enter or Space on a line is the keyboard twin of a click on one of its shifts:
    // the label is out of the tab order, inside a track hidden from
    // assistive technology, so the line is the one way in.
    if (event.key === ' ' || event.key === 'Enter') {
      const blocs = index === -1 ? this.aPourvoir().trous : this.lignesAffichees()[index]?.blocs;
      if (!blocs) {
        return;
      }
      event.preventDefault();
      const bloc = shiftToOpen(blocs, this.openSeatId());
      if (bloc) {
        this.openSeat(bloc);
      } else {
        // Said, never logged: a key pressed on an empty line is not news for the history.
        void this.announcer.announce(
          $localize`:@@railJour.siege.aucuneVacation:Aucune vacation sur cette ligne : pas de siège à ouvrir.`,
        );
      }
      return;
    }
    const last = this.lignesAffichees().length - 1;
    let target: number;
    switch (event.key) {
      case 'ArrowDown':
        target = Math.min(index + 1, last);
        break;
      case 'ArrowUp':
        target = Math.max(index - 1, this.premiereLigne());
        break;
      case 'Home':
        target = this.premiereLigne();
        break;
      case 'End':
        target = last;
        break;
      default:
        return;
    }
    event.preventDefault();
    this.ligneFocus.set(target);
    this.hote.nativeElement.querySelector<HTMLElement>(`[data-ligne="${target}"]`)?.focus();
  }
}
