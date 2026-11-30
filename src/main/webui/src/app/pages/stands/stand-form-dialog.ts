import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  Injector,
  computed,
  inject,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { focusApresSuppression } from '../../core/focus-apres-suppression';
import { ReferenceCrudService } from '../../core/reference-crud.service';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { SolverJobService } from '../../core/solver-job.service';
import {
  JourResolu,
  joursEdition,
  libelleJour,
  plagesOf,
  resoudreHoraires,
} from '../../core/horaire-stand';
import { datesEvenement, decrireJour, premiereErreurHoraire } from './stand-horaires';
import { HoraireReglesEditor } from './horaire-regles-editor';
import { DraftBanner, FormDraft } from '../../shared/brouillon-dialog';
import { StatusMessage } from '../../shared/status-message';
import { GelNotice } from '../../shared/gel-notice';
import { injectGelReferentiel } from '../../core/gel-referentiel.store';
import { readStandDraft, isStandModified } from './stand-brouillon';
import { IndisponibiliteStand, OuvertureStand, Stand } from '../../core/models';
import {
  StandDraft,
  ajouterA,
  brouillonInvalide,
  conflitOuvertureFermeture,
  effectifInvalide,
  effectifOuvertureInvalide,
  hasHorairesToCopy,
  horairesCopiedFrom,
  indisponibiliteInvalide,
  windowsBeyondMaximumCount,
  ouvertureInvalide,
  ouvertureVide,
  patchDansListe,
  plageVide,
  retirerDe,
  toDraft,
  typologiesVides,
  duplicateDraft,
  versStand,
} from './stand-draft';
import { RequiredFields } from '../../core/required-fields';
import { copyName } from '../../core/duplicate';
import { NEW_LOCATION, createLocation } from './new-location';

export interface StandFormData {
  stand: Stand | null;
  /** « Dupliquer »: a creation, prefilled from this stand. */
  modele?: Stand | null;
  /**
   * The fiche stand's « Modifier l'identité » : name, code, headcounts,
   * typologies, location and the three flags, without the schedule — the
   * fiche edits that in its grid, and « Règles » opens the whole form.
   */
  identityOnly?: boolean;
}

/**
 * Add/edit dialog for a stand: identity, staffing bounds, adults-only flag,
 * typologies, and its opening schedule.
 *
 * The schedule is edited on two levels, matching how the backend resolves it:
 * recurring **horaires** state the pattern ("open 10:00-12:00 then 14:00 to
 * closing, every day" — one rule instead of twenty-four dated windows), and
 * dated **exceptions** override them for the single day they name. The preview
 * strip below the editor resolves both against the active group's days, so the
 * effect of a rule is visible without saving and re-reading.
 *
 * The recurring rules are edited by {@link HoraireReglesEditor}, shared with
 * the bulk edit: a rule opens folded, its windows typed as one line.
 *
 * « Copier les horaires de » takes the whole schedule of another stand into
 * the draft — rules, dated exceptions, window effectifs — without saving:
 * most stands follow one of a few typical days, and the preview shows the
 * copy before the form is submitted.
 */
@Component({
  selector: 'app-stand-form-dialog',
  imports: [
    FormsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatCheckboxModule,
    MatButtonModule,
    MatIconModule,
    MatTooltipModule,
    HoraireReglesEditor,
    DraftBanner,
    StatusMessage,
    GelNotice,
  ],
  templateUrl: './stand-form-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StandFormDialog {
  protected readonly store = inject(ReferenceDataStore);
  protected readonly jobs = inject(SolverJobService);
  /** Editing is disabled while a solve/analysis runs, to avoid corrupting the data it reads. */
  protected readonly editingLocked = this.jobs.editingLocked;
  /**
   * A STANDS freeze (ADR 0052) makes the headcounts, the adults-only flag, the
   * typologies and the hours read-only; the name, the location, premium and
   * effort stay editable — the server compares the same fields.
   */
  private readonly gel = injectGelReferentiel();
  protected readonly standsFrozen = computed(() => this.gel.isFrozen('STANDS'));
  protected readonly frozenLocked = computed(() => this.editingLocked() || this.standsFrozen());

  protected readonly dialogRef = inject<MatDialogRef<StandFormDialog, boolean>>(MatDialogRef);
  private readonly data = inject<StandFormData>(MAT_DIALOG_DATA);
  private readonly crud = inject(ReferenceCrudService);
  private readonly hote = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  /** Removing a row destroys the focused button: hand the focus to the section's "add" button. */
  private focusApres(selecteur: string): void {
    focusApresSuppression(this.hote.nativeElement, selecteur, this.injector);
  }

  protected readonly editingId = signal<string | null>(this.data.stand?.id ?? null);
  protected readonly identityOnly = this.data.identityOnly ?? false;
  protected readonly newLocation = NEW_LOCATION;
  /** Creating a location is what a TYPOLOGIES_EMPLACEMENTS freeze refuses (ADR 0052). */
  protected readonly locationsFrozen = computed(() => this.gel.isFrozen('TYPOLOGIES_EMPLACEMENTS'));
  private readonly dialog = inject(MatDialog);
  /** A new stand is a creation, which a STANDS freeze refuses whole. */
  protected readonly creationFrozen = computed(() => this.standsFrozen() && !this.editingId());
  private readonly initial =
    this.data.stand || !this.data.modele
      ? toDraft(this.data.stand)
      : duplicateDraft(this.data.modele, copyName(this.data.modele.nom));
  protected readonly draft = signal<StandDraft>(this.initial);

  /** The interrupted entry, in localStorage: a stand carries no personal data. */
  protected readonly formDraft = new FormDraft<StandDraft>({
    type: 'stand',
    recordId: this.data.stand?.id ?? null,
    modifieLe: this.initial.modifieLe,
    state: () => this.draft(),
    modified: () => isStandModified(this.initial, this.draft()),
    read: (raw) => readStandDraft(raw, this.data.stand?.id ?? null),
    precondition: (draft) => draft.modifieLe,
    apply: (draft) => this.draft.set(draft),
    dialogRef: this.dialogRef,
    cancelResult: false,
  });

  protected readonly effectifInvalid = computed(() => effectifInvalide(this.draft()));
  protected readonly typologiesInvalides = computed(() => typologiesVides(this.draft()));
  /** Names the stand as it was loaded: its id is drawn per edition and tells a reader nothing. */
  protected readonly formTitle = computed(() => {
    const id = this.editingId();
    const name = this.data.stand?.nom?.trim() || id;
    return id
      ? $localize`:@@stands.form.editTitle:Modifier le stand ${name}:nom:`
      : $localize`:@@stands.form.newTitle:Nouveau stand`;
  });
  protected readonly submitLabel = computed(() =>
    this.editingId()
      ? $localize`:@@stands.submit.edit:Modifier le stand`
      : $localize`:@@stands.submit.create:Créer le stand`,
  );

  protected readonly indisponibiliteInvalide = computed(() =>
    indisponibiliteInvalide(this.draft()),
  );

  protected readonly ouvertureInvalide = computed(() => ouvertureInvalide(this.draft()));

  protected readonly conflitOuvertureFermeture = computed(() =>
    conflitOuvertureFermeture(this.draft()),
  );
  protected readonly effectifOuvertureInvalide = computed(() =>
    effectifOuvertureInvalide(this.draft()),
  );

  /** First problem among the recurring rules, or `null` — mirrors the backend's own check. */
  protected readonly erreurHoraires = computed(() =>
    premiereErreurHoraire(this.draft().horaires, Number(this.draft().effectifMax)),
  );

  /** The stand's declared capacity, as the rule editor checks the windows against. */
  protected readonly effectifMaxDeclare = computed(() => Number(this.draft().effectifMax));

  /** The stand's minimum, what a window or a dated opening left without an effectif asks for. */
  protected readonly effectifMinDeclare = computed(() => Number(this.draft().effectifMin));

  /** That minimum as the empty effectif fields' placeholder, empty while the minimum itself is not a number. */
  protected readonly effectifPlaceholder = computed(() => {
    const minimum = this.effectifMinDeclare();
    return Number.isFinite(minimum) && minimum > 0 ? String(minimum) : '';
  });

  /** The edition's days with the end of each one's span: what the rule warnings are judged on. */
  protected readonly joursEdition = computed(() => joursEdition(this.store.creneaux()));

  /** Days the preview covers: the edition's créneaux — what the solver builds from. */
  protected readonly datesEvenement = computed(() => datesEvenement(this.store.creneaux()));

  /** The schedule as the solver will read it, day by day — the point of the whole editor. */
  protected readonly apercu = computed<JourResolu[]>(() => {
    const draft = this.draft();
    return resoudreHoraires(
      {
        plages: plagesOf(draft.ouvertures, draft.indisponibilites),
        horaires: draft.horaires,
      } as Stand,
      this.datesEvenement(),
    );
  });

  protected decrireJour(jour: JourResolu): string {
    return decrireJour(jour);
  }

  /** Stands whose schedule can be copied into this one: every other stand of the edition. */
  /** Only stands carrying a schedule: an empty model would erase the draft's own. */
  protected readonly standsModeles = computed(() =>
    this.store
      .stands()
      .filter((stand) => stand.id !== this.editingId() && hasHorairesToCopy(stand)),
  );

  /** The stand last copied from, or `null` — what the status line and the warning below are about. */
  protected readonly standSource = signal<Stand | null>(null);

  /** Replaces the draft's schedule with `standId`'s, nothing saved: the preview says what came in. */
  protected copyHorairesFrom(standId: string | null): void {
    const source = this.standsModeles().find((stand) => stand.id === standId) ?? null;
    this.standSource.set(source);
    if (source !== null) {
      this.patch(horairesCopiedFrom(source, this.draft()));
    }
  }

  protected readonly copieMessage = computed(() => {
    const source = this.standSource();
    if (source === null) {
      return null;
    }
    const nom = source.nom || source.id;
    const regles = (source.horaires ?? []).length;
    const exceptions = (source.plages ?? []).filter((plage) => !plage.consigne).length;
    return $localize`:@@stands.copieHoraires.faite:Horaires de « ${nom}:nom: » copiés : ${regles}:regles: règle(s), ${exceptions}:exceptions: exception(s) datée(s). Enregistrez pour les conserver.`;
  });

  /**
   * A copied window asking for more seats than this stand holds — the server
   * refuses it, and the rule editor already blocks the submit; this names the
   * cause at the moment of the copy, next to the way out.
   */
  protected readonly copieAvertissement = computed(() => {
    if (this.standSource() === null) {
      return null;
    }
    const effectifMax = this.effectifMaxDeclare();
    const fenetres = windowsBeyondMaximumCount(this.draft(), effectifMax);
    if (fenetres === 0) {
      return null;
    }
    return $localize`:@@stands.copieHoraires.effectifDepasse:${fenetres}:fenetres: fenêtre(s) copiée(s) dépasse(nt) l'effectif maximum de ce stand (${effectifMax}:effectifMax:) : relevez-le, ou baissez leur effectif.`;
  });

  /** Day label of the preview strip: `08/07`, short enough for a dozen cells in a row. */
  protected libelleJour(date: string): string {
    return libelleJour(date);
  }

  /** The location select; « Nouveau lieu… » creates one over this dialog and selects it. */
  protected async chooseLocation(value: string | null): Promise<void> {
    if (value !== NEW_LOCATION) {
      this.patch({ emplacementId: value });
      return;
    }
    // The select shows what was chosen until the new one exists.
    this.patch({ emplacementId: this.draft().emplacementId });
    const created = await createLocation(this.dialog, this.store);
    if (created) {
      this.patch({ emplacementId: created });
    }
  }

  protected patch(patch: Partial<StandDraft>): void {
    this.draft.update((draft) => ({ ...draft, ...patch }));
  }

  protected ajouterIndisponibilite(): void {
    this.patch({ indisponibilites: ajouterA(this.draft().indisponibilites, plageVide()) });
  }

  protected patchIndisponibilite(index: number, patch: Partial<IndisponibiliteStand>): void {
    this.patch({ indisponibilites: patchDansListe(this.draft().indisponibilites, index, patch) });
  }

  protected retirerIndisponibilite(index: number): void {
    this.patch({ indisponibilites: retirerDe(this.draft().indisponibilites, index) });
    this.focusApres('[data-focus="ajouter-indisponibilite"]');
  }

  protected ajouterOuverture(): void {
    this.patch({ ouvertures: ajouterA(this.draft().ouvertures, ouvertureVide()) });
  }

  protected patchOuverture(index: number, patch: Partial<OuvertureStand>): void {
    this.patch({ ouvertures: patchDansListe(this.draft().ouvertures, index, patch) });
  }

  protected retirerOuverture(index: number): void {
    this.patch({ ouvertures: retirerDe(this.draft().ouvertures, index) });
    this.focusApres('[data-focus="ajouter-ouverture"]');
  }

  protected readonly formulaireInvalide = computed(
    () =>
      brouillonInvalide(this.draft()) ||
      this.effectifOuvertureInvalide() ||
      this.erreurHoraires() !== null,
  );

  /**
   * The name and a game category are what a stand cannot go without; the rest
   * the form flags on its fields. The submit says which, never a greyed button.
   */
  protected readonly requiredFields = new RequiredFields(
    () => [
      {
        libelle: $localize`:@@stands.field.nom:Nom`,
        manquant: this.draft().nom.trim() === '',
        nom: 'nom',
      },
      {
        libelle: $localize`:@@stands.field.typologies:Typologies de jeu`,
        manquant: this.typologiesInvalides(),
        nom: 'typologies',
      },
    ],
    () => this.formulaireInvalide(),
  );

  protected async save(): Promise<void> {
    if (!this.requiredFields.check()) {
      return;
    }
    const stand = versStand(this.draft(), this.store.emplacements());
    if (
      await this.crud.save(
        'stands',
        stand,
        this.editingId(),
        $localize`:@@stands.entityLabel:Stand`,
        { text: stand.nom },
        // Reloaded over a concurrent write: what was typed waits as the draft.
        () => this.formDraft.keep(),
      )
    ) {
      this.formDraft.complete();
      this.dialogRef.close(true);
    }
  }
}
