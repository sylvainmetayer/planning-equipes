import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  linkedSignal,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { AnimateursApi } from '../../core/api/animateurs-api';
import {
  ETATS_AUTORISATION,
  libelleEtatAutorisation,
  libelleTypeAutorisation,
} from '../../core/autorisation-labels';
import { errorPrefix } from '../../core/error-message';
import { urlLegifrance } from '../../core/legifrance';
import { Autorisation, EtatAutorisation, TypeAutorisation } from '../../core/models';
import { errorText } from '../../core/resource-state';
import { ApiError } from '../../core/api.service';
import { NewWindowLink } from '../../shared/new-window-link';
import { StatusMessage } from '../../shared/status-message';

interface Saisie {
  etat: EtatAutorisation;
  date: string;
}

/**
 * Where the authorisations of an animateur under 16 on the first day of the event stand: the labour
 * inspectorate's and the legal representative's written agreement, each « à demander », « demandée » or
 * « reçue » with its date, or « sans objet ». States and dates only — the document is never stored here.
 * Shown only to a concerned animateur; each line saves on its own, apart from the fiche. Never locked by a
 * running solve: the follow-up asks nothing of the solver and the server refuses nothing.
 */
@Component({
  selector: 'app-animateur-autorisations',
  // The host is the form grid's child: it spans the grid, not the block inside it
  host: { class: 'span-2' },
  imports: [MatButtonModule, MatFormFieldModule, MatInputModule, NewWindowLink, StatusMessage],
  template: `
    <app-status-message [text]="erreurLecture()" tone="error" />
    @if (suivi(); as s) {
      @if (s.concerne) {
        <div class="subform">
          <div class="subform-header">
            <h3 i18n="@@animateurs.autorisations.titre">Autorisations (moins de 16 ans)</h3>
          </div>
          <p i18n="@@animateurs.autorisations.intro">
            Avant l'événement : l'autorisation de l'inspection du travail (art.
            <a class="legal-article-link" [href]="articleAutorisation" target="_blank" rel="noopener">L4153-3</a>,
            <a class="legal-article-link" [href]="articleDemande" target="_blank" rel="noopener">D4153-5</a>) et l'accord
            écrit du représentant légal (art.
            <a class="legal-article-link" [href]="articleDemande" target="_blank" rel="noopener">D4153-5</a>). Seuls l'état
            et la date sont notés ; le document n'est pas conservé ici. Pour un bénévole, l'autorisation de l'inspection
            n'est due que pour un salarié : choisissez « sans objet ».
          </p>
          <app-status-message [text]="erreur()" tone="error" />
          @for (a of s.autorisations; track a.type) {
            <div class="competence-row">
              <mat-form-field appearance="outline">
                <mat-label>{{ typeLabel(a.type) }}</mat-label>
                <select matNativeControl (change)="setEtat(a.type, $any($event.target).value)">
                  @for (etat of etats; track etat) {
                    <option [value]="etat" [selected]="saisie()[a.type].etat === etat">{{ etatLabel(etat) }}</option>
                  }
                </select>
              </mat-form-field>
              @if (saisie()[a.type].etat === 'DEMANDEE' || saisie()[a.type].etat === 'RECUE') {
                <mat-form-field appearance="outline">
                  <mat-label>{{ dateLabel(saisie()[a.type].etat) }}</mat-label>
                  <input
                    matInput
                    type="date"
                    [value]="saisie()[a.type].date"
                    (input)="setDate(a.type, $any($event.target).value)"
                  />
                </mat-form-field>
              }
              <button matButton class="write-action" type="button" [disabled]="!modifiee(a)" (click)="save(a)">
                <ng-container i18n="@@common.save">Enregistrer</ng-container>
              </button>
            </div>
          }
        </div>
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AnimateurAutorisations {
  private readonly api = inject(AnimateursApi);

  readonly animateurId = input.required<string>();

  protected readonly articleAutorisation = urlLegifrance('L4153-3');
  protected readonly articleDemande = urlLegifrance('D4153-5');
  protected readonly etats = ETATS_AUTORISATION;
  protected readonly typeLabel = libelleTypeAutorisation;
  protected readonly etatLabel = libelleEtatAutorisation;

  private readonly lecture = resource({
    params: () => this.animateurId(),
    loader: ({ params }) => this.api.autorisations(params),
  });
  protected readonly suivi = computed(() =>
    this.lecture.hasValue() ? this.lecture.value() : null,
  );
  protected readonly erreurLecture = errorText(this.lecture);
  protected readonly erreur = signal('');
  /** The stamp a line must send after a stale refusal: the one the server says is now stored, `null` if none. */
  private readonly estampilles = signal<Partial<Record<TypeAutorisation, string | null>>>({});

  /** What is typed, per authorisation, starting again from the stored state at each reading. */
  protected readonly saisie = linkedSignal<
    ReturnType<typeof this.suivi>,
    Record<TypeAutorisation, Saisie>
  >({
    source: this.suivi,
    computation: (suivi) => {
      const lignes = {} as Record<TypeAutorisation, Saisie>;
      for (const a of suivi?.autorisations ?? []) {
        lignes[a.type] = { etat: a.etat, date: a.date ?? '' };
      }
      return lignes;
    },
  });

  protected dateLabel(etat: EtatAutorisation): string {
    return etat === 'DEMANDEE'
      ? $localize`:@@animateurs.autorisations.dateDemande:Date de la demande`
      : $localize`:@@animateurs.autorisations.dateReception:Date de réception`;
  }

  protected setEtat(type: TypeAutorisation, etat: EtatAutorisation): void {
    this.saisie.update((s) => ({ ...s, [type]: { ...s[type], etat } }));
  }

  protected setDate(type: TypeAutorisation, date: string): void {
    this.saisie.update((s) => ({ ...s, [type]: { ...s[type], date } }));
  }

  protected modifiee(a: Autorisation): boolean {
    const s = this.saisie()[a.type];
    return s.etat !== a.etat || (s.date || null) !== a.date;
  }

  protected async save(a: Autorisation): Promise<void> {
    const s = this.saisie()[a.type];
    const surcharge = this.estampilles()[a.type];
    this.erreur.set('');
    try {
      await this.api.saveAutorisation(this.animateurId(), a.type, {
        etat: s.etat,
        date: s.date || null,
        modifieLe: surcharge === undefined ? a.modifieLe : surcharge,
      });
      this.estampilles.update((e) => ({ ...e, [a.type]: undefined }));
      this.lecture.reload();
    } catch (error) {
      // What was typed stays: after a stale refusal the next save overwrites, as the message says.
      if (error instanceof ApiError && error.modificationConcurrente) {
        this.estampilles.update((e) => ({ ...e, [a.type]: error.modifieLe }));
      }
      this.erreur.set(errorPrefix(error));
    }
  }
}
