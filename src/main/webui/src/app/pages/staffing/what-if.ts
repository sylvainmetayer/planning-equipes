import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
  ViewEncapsulation,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { AnalysesApi } from '../../core/api/analyses-api';
import { libelleJour } from '../../core/horaire-stand';
import { Creneau, Hypothesis, HypothesisKind, SimulatedBounds } from '../../core/models';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { RequiredFields } from '../../core/required-fields';
import { errorMessage } from '../../core/error-message';
import { errorText } from '../../core/resource-state';
import { StatusMessage } from '../../shared/status-message';

/** The bounds a row of the panel shows, in column order. */
export const WHAT_IF_COLUMNS: readonly (keyof SimulatedBounds)[] = [
  'minimumTotal',
  'picSimultane',
  'picAvecPause',
  'picRepas',
  'chargeTotal',
  'rotationTotal',
  'enchainementTotal',
  'marge',
  'margeMajeurs',
];

/** « +2 », « −1 », « = »: a gap as the panel prints it. */
export function gap(value: number): string {
  if (value === 0) {
    return '=';
  }
  return value > 0 ? `+${value}` : `−${-value}`;
}

/** Where a hypothesis is made real: the screen of the data it changes. It applies nothing itself. */
export function applyLink(hypothesis: Hypothesis): string[] {
  switch (hypothesis.type) {
    case 'MAJEURS':
    case 'MINEURS':
      return ['/animateurs'];
    case 'STAND_FERME':
    case 'SIEGE_RETIRE':
      return ['/stands', hypothesis.standId ?? ''];
    case 'CRENEAUX_FUSIONNES':
      return ['/calendrier'];
  }
}

/**
 * « Et si… »: the bounds of the Besoin screen recomputed under hypotheses —
 * more or fewer adults or minors, a stand closed for a day or one seat short
 * on a window, two timeslots held as one — each alone and all together,
 * without writing anything or launching a calcul. « Appliquer » only leads to
 * the screen where the change is made. Hidden from a lecteur (`write-action`):
 * the server refuses them a computation.
 */
@Component({
  selector: 'app-staffing-what-if',
  imports: [
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    RouterLink,
    StatusMessage,
  ],
  template: `
    <section class="staffing-what-if write-action" aria-labelledby="staffing-what-if-titre">
      <h2 id="staffing-what-if-titre" class="staffing-verification-titre" i18n="@@staffing.whatIf.title">Et si…</h2>
      <p class="empty-hint" i18n="@@staffing.whatIf.description">
        Les bornes recalculées sous une ou plusieurs hypothèses cumulées, sans rien enregistrer ni lancer de calcul.
      </p>
      <p class="empty-hint" i18n="@@staffing.whatIf.rappel">
        Les bornes disent l'impossible, jamais le faisable : un minimum tenu sous hypothèse ne promet pas qu'un planning existe.
      </p>
      <div class="staffing-verification-actions">
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label i18n="@@staffing.whatIf.type">Hypothèse</mat-label>
          <select matNativeControl name="whatIfType" [ngModel]="type()" (ngModelChange)="setType($event)">
            <option value="MAJEURS" i18n="@@staffing.whatIf.type.majeurs">Majeurs en plus ou en moins</option>
            <option value="MINEURS" i18n="@@staffing.whatIf.type.mineurs">Mineurs en plus ou en moins</option>
            <option value="STAND_FERME" i18n="@@staffing.whatIf.type.standFerme">Stand fermé un jour</option>
            <option value="SIEGE_RETIRE" i18n="@@staffing.whatIf.type.siegeRetire">Un siège de moins sur un stand</option>
            <option value="CRENEAUX_FUSIONNES" i18n="@@staffing.whatIf.type.fusion">Deux créneaux fusionnés</option>
          </select>
        </mat-form-field>
        @if (type() === 'MAJEURS' || type() === 'MINEURS') {
            <mat-form-field appearance="outline" subscriptSizing="dynamic">
              <mat-label i18n="@@staffing.whatIf.nombre">Nombre (négatif : en moins)</mat-label>
              <input matInput type="number" name="whatIfNombre" [ngModel]="count()" (ngModelChange)="count.set($event)" />
            </mat-form-field>
        } @else if (type() === 'CRENEAUX_FUSIONNES') {
            <mat-form-field appearance="outline" subscriptSizing="dynamic">
              <mat-label i18n="@@staffing.whatIf.creneau">Créneau</mat-label>
              <select matNativeControl name="whatIfCreneau" [ngModel]="creneauId()" (ngModelChange)="creneauId.set($event)">
                @for (creneau of creneaux(); track creneau.id) {
                  <option [ngValue]="creneau.id">{{ creneauLabel(creneau) }}</option>
                }
              </select>
            </mat-form-field>
            <mat-form-field appearance="outline" subscriptSizing="dynamic">
              <mat-label i18n="@@staffing.whatIf.creneauSuivant">Créneau suivant</mat-label>
              <select matNativeControl name="whatIfCreneauSuivant" [ngModel]="creneauSuivantId()" (ngModelChange)="creneauSuivantId.set($event)">
                @for (creneau of suivants(); track creneau.id) {
                  <option [ngValue]="creneau.id">{{ creneauLabel(creneau) }}</option>
                }
              </select>
            </mat-form-field>
        } @else {
            <mat-form-field appearance="outline" subscriptSizing="dynamic">
              <mat-label i18n="@@staffing.whatIf.stand">Stand</mat-label>
              <select matNativeControl name="whatIfStand" [ngModel]="standId()" (ngModelChange)="standId.set($event)">
                @for (stand of stands(); track stand.id) {
                  <option [value]="stand.id">{{ stand.nom }}</option>
                }
              </select>
            </mat-form-field>
            <mat-form-field appearance="outline" subscriptSizing="dynamic">
              <mat-label i18n="@@staffing.whatIf.date">Jour</mat-label>
              <select matNativeControl name="whatIfDate" [ngModel]="date()" (ngModelChange)="date.set($event)">
                @for (jour of jours(); track jour) {
                  <option [value]="jour">{{ dayLabel(jour) }}</option>
                }
              </select>
            </mat-form-field>
            @if (type() === 'SIEGE_RETIRE') {
              <mat-form-field appearance="outline" subscriptSizing="dynamic">
                <mat-label i18n="@@staffing.whatIf.debut">De (facultatif)</mat-label>
                <input matInput type="time" name="whatIfDebut" [ngModel]="debut()" (ngModelChange)="debut.set($event)" />
              </mat-form-field>
              <mat-form-field appearance="outline" subscriptSizing="dynamic">
                <mat-label i18n="@@staffing.whatIf.fin">À (facultatif)</mat-label>
                <input matInput type="time" name="whatIfFin" [ngModel]="fin()" (ngModelChange)="fin.set($event)" />
              </mat-form-field>
            }
        }
        <button matButton="outlined" type="button" class="write-action" (click)="add()" i18n="@@staffing.whatIf.add">Ajouter l'hypothèse</button>
      </div>
      @if (requiredFields.message(); as message) {
        <p class="field-error form-refus" role="alert">{{ message }}</p>
      }
      @if (simulation.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      <app-status-message [text]="erreurReferentiel()" tone="error" />
      <app-status-message [text]="erreur()" tone="error" />
      @if (resultat(); as sim) {
        <div class="table-wrapper">
          <table class="staffing-what-if-table">
            <caption class="visually-hidden" i18n="@@staffing.whatIf.caption">
              Les bornes du besoin sous chaque hypothèse, et leur écart à l'édition telle qu'elle est
            </caption>
            <thead>
              <tr>
                <th scope="col" i18n="@@staffing.whatIf.col.hypothese">Hypothèse</th>
                <th scope="col" i18n="@@staffing.whatIf.col.minimum">Minimum</th>
                <th scope="col" i18n="@@staffing.whatIf.col.pic">Pic simultané</th>
                <th scope="col" i18n="@@staffing.whatIf.col.picPause">Pic avec pause</th>
                <th scope="col" i18n="@@staffing.whatIf.col.picRepas">Pic repas</th>
                <th scope="col" i18n="@@staffing.whatIf.col.charge">Charge</th>
                <th scope="col" i18n="@@staffing.whatIf.col.rotation">Rotation</th>
                <th scope="col" i18n="@@staffing.whatIf.col.enchainement">Enchaînement</th>
                <th scope="col" i18n="@@staffing.whatIf.col.marge">Marge</th>
                <th scope="col" i18n="@@staffing.whatIf.col.margeMajeurs">Marge en majeurs</th>
                <th scope="col"><span class="visually-hidden" i18n="@@staffing.whatIf.col.actions">Actions</span></th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <th scope="row" i18n="@@staffing.whatIf.avant">L'édition telle qu'elle est</th>
                @for (colonne of colonnes; track colonne) {
                  <td>{{ sim.avant[colonne] }}</td>
                }
                <td></td>
              </tr>
              @for (effet of sim.parHypothese; track $index) {
                <tr>
                  <th scope="row">{{ hypothesisLabel(effet.hypothese) }}</th>
                  @for (colonne of colonnes; track colonne) {
                    <td>{{ effet.bornes[colonne] }} <span class="staffing-what-if-ecart">({{ gapLabel(effet.ecart[colonne]) }})</span></td>
                  }
                  <td class="staffing-what-if-actions">
                    <a matButton class="write-action" [routerLink]="applyRoute(effet.hypothese)" i18n="@@staffing.whatIf.apply">Appliquer</a>
                    <button matButton type="button" class="write-action" (click)="remove($index)" i18n="@@staffing.whatIf.remove">Retirer</button>
                  </td>
                </tr>
              }
              @if (sim.parHypothese.length > 1) {
                <tr>
                  <th scope="row" i18n="@@staffing.whatIf.ensemble">Toutes ensemble</th>
                  @for (colonne of colonnes; track colonne) {
                    <td>{{ sim.apres[colonne] }} <span class="staffing-what-if-ecart">({{ gapLabel(sim.ecart[colonne]) }})</span></td>
                  }
                  <td></td>
                </tr>
              }
            </tbody>
          </table>
        </div>
        <p class="empty-hint" i18n="@@staffing.whatIf.apply.hint">« Appliquer » ouvre l'écran où faire le changement ; rien n'est modifié d'ici.</p>
      }
    </section>
  `,
  // Global by design (AGENTS.md): loaded with the route, unscoped.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StaffingWhatIf {
  private readonly api = inject(AnalysesApi);
  private readonly store = inject(ReferenceDataStore);

  protected readonly colonnes = WHAT_IF_COLUMNS;
  protected readonly gapLabel = gap;
  protected readonly applyRoute = applyLink;

  protected readonly type = signal<HypothesisKind>('MAJEURS');
  protected readonly count = signal<number | null>(1);
  protected readonly standId = signal<string | null>(null);
  protected readonly date = signal<string | null>(null);
  protected readonly debut = signal<string | null>(null);
  protected readonly fin = signal<string | null>(null);
  protected readonly creneauId = signal<number | null>(null);
  protected readonly creneauSuivantId = signal<number | null>(null);

  /** The hypotheses asked, in order; each change recomputes the bounds. */
  readonly hypotheses = signal<Hypothesis[]>([]);

  protected readonly simulation = resource({
    params: () => this.hypotheses(),
    loader: ({ params }) =>
      params.length === 0 ? Promise.resolve(null) : this.api.simulateStaffing(params),
  });
  protected readonly erreur = errorText(this.simulation);
  protected readonly resultat = computed(() =>
    this.simulation.hasValue() ? this.simulation.value() : null,
  );

  protected readonly stands = computed(() =>
    [...this.store.stands()].sort((a, b) => a.nom.localeCompare(b.nom)),
  );
  protected readonly creneaux = computed(() =>
    [...this.store.creneaux()].sort(
      (a, b) => a.date.localeCompare(b.date) || a.heureDebut.localeCompare(b.heureDebut),
    ),
  );
  protected readonly jours = computed(() => [...new Set(this.creneaux().map((c) => c.date))]);
  /** The timeslots that may follow the first one chosen: the same day, starting within it. */
  protected readonly suivants = computed(() => {
    const premier = this.creneaux().find((c) => c.id === this.creneauId());
    return premier
      ? this.creneaux().filter(
          (c) =>
            c.date === premier.date &&
            c.heureDebut > premier.heureDebut &&
            c.heureDebut <= premier.heureFin,
        )
      : [];
  });

  protected readonly requiredFields = new RequiredFields(() => {
    const type = this.type();
    const equipe = type === 'MAJEURS' || type === 'MINEURS';
    const fusion = type === 'CRENEAUX_FUSIONNES';
    return [
      {
        libelle: $localize`:@@staffing.whatIf.nombre.requis:un nombre non nul`,
        manquant: equipe && !this.count(),
        nom: 'whatIfNombre',
      },
      {
        libelle: $localize`:@@staffing.whatIf.stand.requis:le stand`,
        manquant: !equipe && !fusion && !this.standId(),
        nom: 'whatIfStand',
      },
      {
        libelle: $localize`:@@staffing.whatIf.date.requis:le jour`,
        manquant: !equipe && !fusion && !this.date(),
        nom: 'whatIfDate',
      },
      {
        libelle: $localize`:@@staffing.whatIf.creneau.requis:les deux créneaux`,
        manquant: fusion && (this.creneauId() === null || this.creneauSuivantId() === null),
        nom: 'whatIfCreneau',
      },
    ];
  });

  /** Set when the stands and timeslots could not be read: the lists stay empty and say why. */
  protected readonly erreurReferentiel = signal('');
  private referentielLu = false;

  /** The stands and timeslots are read once, the first time a hypothesis needs them. */
  protected setType(type: HypothesisKind): void {
    this.type.set(type);
    if (type !== 'MAJEURS' && type !== 'MINEURS' && !this.referentielLu) {
      this.referentielLu = true;
      this.store
        .reload(['stands', 'creneaux'])
        .catch((erreur: unknown) => this.erreurReferentiel.set(errorMessage(erreur)));
    }
  }

  protected add(): void {
    if (!this.requiredFields.check()) {
      return;
    }
    const type = this.type();
    const hypothese: Hypothesis =
      type === 'MAJEURS' || type === 'MINEURS'
        ? { type, nombre: this.count() }
        : type === 'CRENEAUX_FUSIONNES'
          ? { type, creneauId: this.creneauId(), creneauSuivantId: this.creneauSuivantId() }
          : {
              type,
              standId: this.standId(),
              date: this.date(),
              debut: type === 'SIEGE_RETIRE' && this.debut() && this.fin() ? this.debut() : null,
              fin: type === 'SIEGE_RETIRE' && this.debut() && this.fin() ? this.fin() : null,
            };
    this.hypotheses.update((liste) => [...liste, hypothese]);
  }

  protected remove(index: number): void {
    this.hypotheses.update((liste) => liste.filter((_, i) => i !== index));
  }

  protected dayLabel(jour: string): string {
    return libelleJour(jour);
  }

  protected creneauLabel(creneau: Creneau): string {
    return `${libelleJour(creneau.date)} ${creneau.heureDebut.slice(0, 5)}–${creneau.heureFin.slice(0, 5)}`;
  }

  protected hypothesisLabel(hypothese: Hypothesis): string {
    const count = hypothese.nombre ?? 0;
    const stand =
      this.store.stands().find((s) => s.id === hypothese.standId)?.nom ?? hypothese.standId ?? '';
    const jour = hypothese.date ? libelleJour(hypothese.date) : '';
    switch (hypothese.type) {
      case 'MAJEURS':
        return $localize`:@@staffing.whatIf.label.majeurs:${gap(count)}:nombre: majeur(s)`;
      case 'MINEURS':
        return $localize`:@@staffing.whatIf.label.mineurs:${gap(count)}:nombre: mineur(s)`;
      case 'STAND_FERME':
        return $localize`:@@staffing.whatIf.label.standFerme:${stand}:stand: fermé le ${jour}:jour:`;
      case 'SIEGE_RETIRE':
        return hypothese.debut && hypothese.fin
          ? $localize`:@@staffing.whatIf.label.siegeFenetre:Un siège de moins sur ${stand}:stand: le ${jour}:jour:, de ${hypothese.debut.slice(0, 5)}:debut: à ${hypothese.fin.slice(0, 5)}:fin:`
          : $localize`:@@staffing.whatIf.label.siege:Un siège de moins sur ${stand}:stand: le ${jour}:jour:`;
      case 'CRENEAUX_FUSIONNES': {
        const premier = this.store.creneaux().find((c) => c.id === hypothese.creneauId);
        const suivant = this.store.creneaux().find((c) => c.id === hypothese.creneauSuivantId);
        const a = premier ? this.creneauLabel(premier) : String(hypothese.creneauId);
        const b = suivant
          ? `${suivant.heureDebut.slice(0, 5)}–${suivant.heureFin.slice(0, 5)}`
          : String(hypothese.creneauSuivantId);
        return $localize`:@@staffing.whatIf.label.fusion:${a}:premier: et ${b}:suivant: fusionnés`;
      }
    }
  }
}
