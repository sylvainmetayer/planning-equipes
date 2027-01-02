import { longDayLabel } from '../../core/date-utils';
import { NgTemplateOutlet } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  ElementRef,
  inject,
  Injector,
  OnInit,
  signal,
  ViewEncapsulation,
} from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatDialog } from '@angular/material/dialog';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AnimateurFormData, AnimateurFormDialog } from '../animateurs/animateur-form-dialog';
import { PostesApi } from '../../core/api/postes-api';
import { focusApresSuppression } from '../../core/focus-apres-suppression';
import { resumePublication } from '../../core/publication';
import { telHref } from '../../core/tel-href';
import { JourJService } from '../../core/jour-j.service';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { RequiredFields } from '../../core/required-fields';
import {
  AbsenceJourJ,
  FreedPerson,
  EtatJourJ,
  PosteAPourvoir,
  SuggestionsReparation,
  SignalementJourJ,
  StandClosure,
} from '../../core/models';
import { lateLabel, motifLabel } from '../../core/signalement-wording';
import { NotificationService } from '../../core/notification.service';
import { SolverJobService } from '../../core/solver-job.service';
import { compareDelta } from '../../shared/affectation-explanation-rules';
import { bandeLabel } from '../../core/consigne-wording';
import { ConfirmService } from '../../shared/confirm-dialog';
import {
  alerteLibelle,
  aucuneSuggestion,
  blocageDuPoste,
  chargeRestante,
  positionPersonne,
  searchPeople,
  dayCounters,
  dejaDeService,
  dayHeader,
  mergeSuggestions,
  dateLongue,
  timeInWords,
  nextBatch,
  nomDuCandidat,
  nonPublieLibelle,
  plage,
  nobodyForTheSeat,
  suggestionsScope,
  prevenirLibelle,
  hasUnseenCandidates,
  resumeDuJour,
} from './jour-j-wording';
import { StatusMessage } from '../../shared/status-message';
import { AujourdhuiTv } from './aujourdhui-tv';
import { DayNotes } from '../../shared/day-notes/day-notes';
import { ContactUrgence } from '../../shared/contact-urgence';
import { EditionInactiveNote } from '../../shared/edition-inactive-note';
import { EditionStore } from '../../core/edition.store';
import { isEditionInactive } from '../../core/edition-inactive';

/** A hole of the day, labelled once: the template never calls a function per row. */
interface Trou extends PosteAPourvoir {
  plage: string;
  blocage: string;
}

/**
 * « Aujourd'hui » — the hub of the event day (formerly « Mode jour J »):
 * somebody did not show up, and their seats have to change hands now.
 *
 * <p>Read top down as the gesture goes: the day at a glance and a search to
 * find anybody among the roster → what is new since this morning (the absences
 * and the seats they opened, the reports from the espaces, the wall display's
 * alerts) → the holes everybody already knew, faded. A seat of the timeslot
 * under way is repaired too: the server splits it at « now » and the
 * replacement covers the rest of it (ADR 0066).
 *
 * <p>It never starts a solve — every write is the repair assistant's surgical
 * UPDATE. The one mail it sends is « Prévenir les N personnes », the targeted
 * publication of the Diffuser screen, to the people whose schedule moved and to
 * nobody else, after a confirmation.
 */
@Component({
  selector: 'app-jour-j-page',
  imports: [
    EditionInactiveNote,
    ContactUrgence,
    DayNotes,
    AujourdhuiTv,
    StatusMessage,
    FormsModule,
    NgTemplateOutlet,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
  ],
  templateUrl: './jour-j-page.html',
  styleUrls: ['../../../styles/animateur-form.css', './jour-j-page.css'],
  // Global by design (AGENTS.md): loaded with the route, unscoped like the partial it was.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class JourJPage implements OnInit {
  /** The edition worked in is not the active one: what reaches outside is refused (ADR 0072). */
  protected readonly editionInactive = inject(EditionStore).inactive;
  protected readonly telHref = telHref;
  protected readonly longDayLabel = longDayLabel;
  protected readonly position = positionPersonne;

  private readonly jourJ = inject(JourJService);
  private readonly postesApi = inject(PostesApi);
  private readonly notifications = inject(NotificationService);
  private readonly confirm = inject(ConfirmService);
  private readonly dialog = inject(MatDialog);
  private readonly hote = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  /**
   * A solve holding the edition refuses this write in 409 — its landing
   * rewrites every seat from the plan it started on: the buttons wait for it.
   */
  protected readonly editingLocked = inject(SolverJobService).editingLocked;

  protected readonly etat = signal<EtatJourJ | null>(null);
  /** `?date=`: another journée read whole, the next one offered as « Demain »; none is the server's day. */
  protected readonly jourDemande = signal<string | null>(null);
  /** The journée after the one on screen, from the server's (possibly simulated) clock. */
  protected readonly demain = computed(() => {
    const date = this.etat()?.date;
    if (!date) {
      return null;
    }
    const lendemain = new Date(`${date}T00:00:00Z`);
    lendemain.setUTCDate(lendemain.getUTCDate() + 1);
    return lendemain.toISOString().slice(0, 10);
  });
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly chargement = signal(false);
  protected readonly erreur = signal('');

  /** The name typed in the search: the roster is found, never scrolled. */
  protected readonly recherche = signal('');
  protected readonly trouves = computed(() => searchPeople(this.etat(), this.recherche()));
  /** The results change under the field without a word otherwise. */
  protected readonly trouvesAnnonce = computed(() => {
    if (this.recherche().trim().length < 2) {
      return '';
    }
    const count = this.trouves().length;
    return $localize`:@@aujourdhui.recherche.trouves:${count}:count: personne(s) trouvée(s)`;
  });

  /** Which animateur's "marquer absent" panel is open. Only ever one at a time. */
  protected readonly candidatAbsence = signal<string | null>(null);
  protected readonly raison = signal('');
  protected readonly enCoursDAbsence = signal(false);

  /** Suggestions already fetched, by poste id — one entry per hole the operator opened. */
  protected readonly suggestionsParPoste = signal<Record<string, SuggestionsReparation>>({});
  /** Poste ids whose suggestion call is in flight, so each card spins on its own. */
  protected readonly rechercheEnCours = signal<string[]>([]);
  /** Poste id being written right now, so only its buttons are disabled. */
  protected readonly affectationEnCours = signal<string | null>(null);
  /** The targeted publication in flight. */
  protected readonly notifyBusy = signal(false);

  protected readonly resume = computed(() => resumeDuJour(this.etat()));
  protected readonly entete = computed(() => dayHeader(this.etat()));
  protected readonly dateLongue = computed(() => dateLongue(this.etat()));
  /** The day's consigne (issue #4), worded for the banner; empty on an ordinary day. */
  protected readonly consigne = computed(() => {
    const consigne = this.etat()?.consigne ?? null;
    return consigne
      ? { bande: bandeLabel(consigne.fermetureDebut, consigne.fermetureFin), motif: consigne.motif }
      : null;
  });

  protected readonly aPrevenir = computed(() => this.etat()?.aPrevenir ?? []);
  protected readonly prevenir = computed(() => prevenirLibelle(this.aPrevenir().length));
  protected readonly nonPublie = computed(() => nonPublieLibelle(this.aPrevenir().length));

  protected readonly alertes = computed(() =>
    (this.etat()?.alertes ?? []).map((alerte) => ({
      cle: `${alerte.type}-${alerte.standNom}-${alerte.start}-${alerte.nom ?? ''}`,
      libelle: alerteLibelle(alerte),
    })),
  );

  private readonly trous = computed<Trou[]>(() =>
    (this.etat()?.postesAPourvoir ?? []).map((poste: PosteAPourvoir) => ({
      ...poste,
      plage: plage(poste.heureDebut, poste.heureFin),
      blocage: blocageDuPoste(poste),
    })),
  );
  /** Seats the published plan had somebody on: opened this morning, by an absence. */
  protected readonly trousNouveaux = computed(() => this.trous().filter((trou) => trou.nouveau));
  /** The holes of the plan as it was published: everybody already knew them. */
  protected readonly trousConnus = computed(() => this.trous().filter((trou) => !trou.nouveau));

  /** The header's counters, worded once. */
  protected readonly compteurs = computed(() => {
    const etat = this.etat();
    return etat ? dayCounters(etat, this.trousNouveaux().length, this.trousConnus().length) : null;
  });

  /** Absences reported from the espaces and not settled yet (issue #533), worded. */
  protected readonly signalements = computed(() =>
    (this.etat()?.signalements ?? []).map((signalement: SignalementJourJ) => ({
      ...signalement,
      objet:
        signalement.portee === 'JOUR'
          ? $localize`:@@jourJ.signalement.journee:toute la journée`
          : `${signalement.standNom ?? signalement.standId ?? ''} · ${plage(signalement.heureDebut, signalement.heureFin)}`,
      motifLibelle: reasonLabel(signalement),
    })),
  );
  /** The report being settled right now, so only its buttons wait. */
  protected readonly reportBusy = signal<number | null>(null);

  /** « Il manque quelqu'un » from the responsables de stand: the shift, never a person. */
  protected readonly manques = computed(() =>
    (this.etat()?.manques ?? []).map((manque) => ({
      ...manque,
      jour: manque.debut.slice(0, 10),
      objet: `${manque.standNom} · ${plage(manque.debut.slice(11), manque.fin.slice(11))}`,
    })),
  );
  protected readonly manqueBusy = signal<number | null>(null);

  protected readonly absences = computed(() =>
    (this.etat()?.absences ?? []).map((absence: AbsenceJourJ) => ({
      ...absence,
      // Nothing cancellable means no block button: it would call an endpoint
      // whose filter finds nothing and answers "impossible", on a control the
      // screen itself had offered.
      annulable: absence.entrees.some((entree) => entree.annulable),
      entrees: absence.entrees.map((entree) => ({
        ...entree,
        plage: plage(entree.heureDebut, entree.heureFin),
      })),
    })),
  );

  /* ----------------------- « Fermer maintenant » ------------------------- */

  private readonly referenceData = inject(ReferenceDataStore);
  /** Stands closed from here for the rest of today, read with the day. */
  protected readonly fermetures = signal<StandClosure[]>([]);
  /** The stands ticked for the next closure. */
  protected readonly standsCoches = signal<ReadonlySet<string>>(new Set());
  protected readonly raisonFermeture = signal('');
  /** What is typed to narrow the list of stands, by name. */
  protected readonly filtreStands = signal('');
  protected readonly heure = timeInWords;
  protected readonly closureInProgress = signal(false);
  /** Who the last closure freed: kept on screen until the next one, to be called and placed. */
  protected readonly liberes = signal<FreedPerson[]>([]);
  /** The stands still open for the rest of the day, by name. */
  protected readonly standsFermables = computed(() => {
    const fermes = new Set(this.fermetures().map((fermeture) => fermeture.standId));
    return this.referenceData
      .stands()
      .filter((stand) => !fermes.has(stand.id))
      .filter((stand) => matchesFilter(stand.nom, this.filtreStands()))
      .map((stand) => ({ id: stand.id, nom: stand.nom }))
      .sort((a, b) => a.nom.localeCompare(b.nom));
  });
  protected readonly closureRequired = new RequiredFields(() => [
    {
      libelle: $localize`:@@aujourdhui.fermer.stands:Stands à fermer`,
      manquant: this.standsCoches().size === 0,
      nom: 'fermer-stand',
    },
    {
      libelle: $localize`:@@aujourdhui.fermer.motif:Raison de la fermeture`,
      manquant: this.raisonFermeture().trim() === '',
      nom: 'raison-fermeture',
    },
  ]);

  protected cocher(standId: string, coche: boolean): void {
    this.standsCoches.update((courant) => {
      const suivant = new Set(courant);
      if (coche) {
        suivant.add(standId);
      } else {
        suivant.delete(standId);
      }
      return suivant;
    });
  }

  /**
   * Closes the ticked stands from now. Confirmed first: the seats ahead leave
   * the plan and reopening a stand does not give them back.
   */
  protected async fermerMaintenant(): Promise<void> {
    if (!this.closureRequired.check()) {
      return;
    }
    const standIds = [...this.standsCoches()];
    const ok = await this.confirm.ask({
      title:
        standIds.length === 1
          ? $localize`:@@aujourdhui.fermer.confirmationTitre.un:Fermer 1 stand maintenant ?`
          : $localize`:@@aujourdhui.fermer.confirmationTitre:Fermer ${standIds.length}:count: stands maintenant ?`,
      message: $localize`:@@aujourdhui.fermer.confirmation:Les sièges à venir de ces stands disparaissent du planning, et rouvrir un stand ne les rend pas. Le créneau en cours est coupé à l'heure ; ce qui a été tenu reste au nom de ses titulaires.`,
      confirmLabel: $localize`:@@aujourdhui.fermer.envoyer:Fermer maintenant`,
    });
    if (!ok) {
      return;
    }
    this.closureInProgress.set(true);
    try {
      const issue = await this.jourJ.fermer(standIds, this.raisonFermeture());
      const retires = issue.stands.reduce((somme, stand) => somme + stand.seatsRemoved, 0);
      const coupes = issue.stands.reduce((somme, stand) => somme + stand.seatsCut, 0);
      this.notifications.notify({
        title: closedTitle(issue.stands.length, this.heure(issue.since)),
        message: closedDetail(retires, coupes),
        variant: 'success',
      });
      this.standsCoches.set(new Set());
      this.raisonFermeture.set('');
      await Promise.all([this.referenceData.reload(['stands']), this.recharger()]);
    } catch (error) {
      this.notifications.notify({
        title: $localize`:@@aujourdhui.fermer.echec:Fermeture refusée`,
        message: messageDe(error),
        variant: 'error',
        timeout: 0,
      });
    } finally {
      this.closureInProgress.set(false);
    }
  }

  protected async rouvrir(fermeture: StandClosure): Promise<void> {
    try {
      await this.jourJ.rouvrir(fermeture.standId);
      this.notifications.notify({
        title: $localize`:@@aujourdhui.fermer.rouvert:${fermeture.standName}:stand: est rouvert`,
        message: $localize`:@@aujourdhui.fermer.rouvert.detail:Ses sièges ne sont pas rendus : le prochain calcul, ou une affectation à la main, les pourvoit.`,
        variant: 'success',
      });
      await Promise.all([this.referenceData.reload(['stands']), this.recharger()]);
    } catch (error) {
      this.notifications.notify({
        title: $localize`:@@aujourdhui.fermer.rouvrirEchec:Réouverture impossible`,
        message: messageDe(error),
        variant: 'error',
      });
    }
  }

  ngOnInit(): void {
    // The card lists the stands itself: arriving here by an address must not depend on another page.
    void this.referenceData.reload(['stands', 'typologies', 'creneaux']);
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((params) => {
      const jour = params.get('date');
      if (jour !== this.jourDemande()) {
        // The writes go to the day asked for: another day's people must not stay under them.
        this.etat.set(null);
        this.fermerAbsence();
      }
      this.jourDemande.set(jour);
      void this.recharger();
    });
  }

  /** Number of the last reading started: an older one answering late is dropped. */
  private lecture = 0;

  protected async recharger(): Promise<void> {
    const lecture = ++this.lecture;
    this.chargement.set(true);
    this.erreur.set('');
    try {
      const etat = await this.jourJ.etat(this.jourDemande() ?? undefined);
      if (lecture !== this.lecture) {
        return;
      }
      this.etat.set(etat);
      const fermetures = await this.jourJ.fermetures();
      this.fermetures.set(fermetures.closures);
      this.liberes.set(fermetures.freed);
    } catch (error) {
      if (lecture === this.lecture) {
        this.erreur.set(messageDe(error));
      }
    } finally {
      if (lecture === this.lecture) {
        this.chargement.set(false);
      }
    }
  }

  /** The paper for the day the network fails: the sheet says it holds personal data, and so does the notice. */
  protected async printControlSheet(): Promise<void> {
    try {
      await this.jourJ.controlSheet(this.jourDemande() ?? undefined);
      this.notifications.notify({
        title: $localize`:@@aujourdhui.feuille.titre:Feuille de régie`,
        message: $localize`:@@aujourdhui.feuille.detail:Elle porte les numéros de téléphone : gardez-la sous clé et détruisez-la après l'événement.`,
        variant: 'info',
      });
    } catch (error) {
      this.erreur.set(messageDe(error));
    }
  }

  /** The counters of the header lead to a section of this very page. */
  protected allerA(section: string): void {
    document.getElementById(section)?.scrollIntoView({ block: 'start' });
  }

  protected charge(postesRestants: number): string {
    return chargeRestante({ postesRestants });
  }

  /* ------------------------------- Absence ------------------------------- */

  protected absentLabel(nom: string): string {
    return $localize`:@@aujourdhui.absent.label:Marquer absent : ${nom}:nom:`;
  }

  /** The button leaves for the confirmation: the focus goes to its « Raison ». */
  protected ouvrirAbsence(animateurId: string): void {
    this.candidatAbsence.set(animateurId);
    this.raison.set('');
    this.focus(['[data-raison]']);
  }

  /** « Annuler » : the confirmation closes, the focus goes back to the button it replaced. */
  protected cancelOpenAbsence(animateurId: string): void {
    this.fermerAbsence();
    this.focus([`[data-absent-pour="${animateurId}"]`]);
  }

  private focus(selecteurs: readonly string[]): void {
    focusApresSuppression(this.hote.nativeElement, selecteurs, this.injector);
  }

  protected fermerAbsence(): void {
    this.candidatAbsence.set(null);
    this.raison.set('');
  }

  /**
   * Writes the absence and goes straight to the holes it opened: the freed
   * seats come back in the answer — the rest of the timeslot under way
   * included, split at « now » —, so their suggestions are fetched one after
   * the other rather than all at once: each call costs the server twenty full
   * analyses of the plan.
   */
  protected async markAbsent(animateurId: string): Promise<void> {
    this.enCoursDAbsence.set(true);
    try {
      const marquee = await this.jourJ.marquerAbsent(
        animateurId,
        this.raison(),
        this.jourDemande() ?? undefined,
      );
      this.fermerAbsence();
      this.recherche.set('');
      this.notifications.notify({
        title: $localize`:@@jourJ.absence.faite:${marquee.nomAffiche}:nom: est marqué absent`,
        // The log outlives the session on a shared computer: it keeps the id.
        titreJournal: $localize`:@@jourJ.absence.faite.journal:${marquee.animateurId}:id: est marqué absent`,
        message: $localize`:@@jourJ.absence.detail:${marquee.entrees.length}:creneaux: créneau(x) indisponibles, ${marquee.postesLiberes.length}:postes: siège(s) libéré(s).`,
        variant: 'success',
      });
      await this.recharger();
      // The person's row left with the search: the focus goes to the first
      // place freed — scrolled to by the focus — else back to the search.
      const premier = marquee.postesLiberes[0]?.posteId;
      this.focus([
        ...(premier ? [`[data-poste="${premier}"] .jour-j-cible`] : []),
        '[data-page-filter]',
      ]);
      await Promise.all(
        marquee.postesLiberes.map((poste) => this.chercherRemplacants(poste.posteId)),
      );
    } catch (error) {
      // A contradiction with an existing exception, or a locked seat: the
      // server names both sides, so the message is shown whole and kept open.
      this.notifications.notify({
        title: $localize`:@@jourJ.absence.refusee:Absence refusée`,
        message: messageDe(error),
        variant: 'error',
        timeout: 0,
      });
    } finally {
      this.enCoursDAbsence.set(false);
    }
  }

  protected async cancelAbsence(animateurId: string, creneauId?: number): Promise<void> {
    try {
      await this.jourJ.annulerAbsence(animateurId, this.jourDemande() ?? undefined, creneauId);
      await this.recharger();
    } catch (error) {
      this.notifications.notify({
        title: $localize`:@@jourJ.annulation.echec:Annulation impossible`,
        message: messageDe(error),
        variant: 'error',
      });
    }
  }

  /* ------------------ Reports from the espaces (issue #533) --------------- */

  /**
   * « Marquer absent et remplacer »: the absence the animateur reported is
   * observed — marked on the day or on the one timeslot — and the freed seats
   * go straight to their replacement search, like a « marquer absent ».
   */
  protected async traiterSignalement(signalementId: number): Promise<void> {
    this.reportBusy.set(signalementId);
    try {
      const marquee = await this.jourJ.traiterSignalement(signalementId);
      this.notifications.notify({
        title: $localize`:@@jourJ.absence.faite:${marquee.nomAffiche}:nom: est marqué absent`,
        // The log outlives the session on a shared computer: it keeps the id.
        titreJournal: $localize`:@@jourJ.absence.faite.journal:${marquee.animateurId}:id: est marqué absent`,
        message: $localize`:@@jourJ.absence.detail:${marquee.entrees.length}:creneaux: créneau(x) indisponibles, ${marquee.postesLiberes.length}:postes: siège(s) libéré(s).`,
        variant: 'success',
      });
      await this.recharger();
      await Promise.all(
        marquee.postesLiberes.map((poste) => this.chercherRemplacants(poste.posteId)),
      );
    } catch (error) {
      this.notifications.notify({
        title: $localize`:@@jourJ.absence.refusee:Absence refusée`,
        message: messageDe(error),
        variant: 'error',
        timeout: 0,
      });
    } finally {
      this.reportBusy.set(null);
    }
  }

  /** « Classer »: read, and nothing to change in the plan. */
  protected async classerSignalement(signalementId: number): Promise<void> {
    this.reportBusy.set(signalementId);
    try {
      await this.jourJ.classerSignalement(signalementId);
      await this.recharger();
    } catch (error) {
      this.notifications.notify({
        title: $localize`:@@jourJ.signalement.classementEchec:Classement impossible`,
        message: messageDe(error),
        variant: 'error',
      });
    } finally {
      this.reportBusy.set(null);
    }
  }

  /** « Classer » a manque reported by a responsable de stand: read, nothing to change in the plan. */
  protected async classerManque(manqueId: number): Promise<void> {
    this.manqueBusy.set(manqueId);
    try {
      await this.jourJ.classerManque(manqueId);
      await this.recharger();
    } catch (error) {
      this.notifications.notify({
        title: $localize`:@@jourJ.manque.classementEchec:Classement impossible`,
        message: messageDe(error),
        variant: 'error',
      });
    } finally {
      this.manqueBusy.set(null);
    }
  }

  /* ----------------------------- Remplacement ---------------------------- */

  protected enRecherche(posteId: string): boolean {
    return this.rechercheEnCours().includes(posteId);
  }

  protected suggestionsDe(posteId: string): SuggestionsReparation | null {
    return this.suggestionsParPoste()[posteId] ?? null;
  }

  protected portee(posteId: string): string {
    return suggestionsScope(this.suggestionsDe(posteId));
  }

  protected vide(posteId: string): boolean {
    return aucuneSuggestion(this.suggestionsDe(posteId));
  }

  /** Eligible candidates remain that no search on this seat has simulated. */
  protected canSearchFurther(posteId: string): boolean {
    return hasUnseenCandidates(this.suggestionsDe(posteId));
  }

  /** Nobody in the whole pool, once every eligible candidate was simulated; empty otherwise. */
  protected personne(posteId: string): string {
    return nobodyForTheSeat(this.suggestionsDe(posteId));
  }

  /**
   * The seat's one button: the first search, or — once a search found nobody
   * with candidates left unseen — the next batches (« Chercher plus loin »).
   */
  protected rechercher(posteId: string): Promise<void> {
    return this.vide(posteId) && this.canSearchFurther(posteId)
      ? this.searchFurther(posteId)
      : this.chercherRemplacants(posteId);
  }

  /** The candidates of one hole, already named and ranked by the server — and reachable. */
  protected candidats(posteId: string) {
    const suggestions = this.suggestionsDe(posteId);
    const etat = this.etat();
    return (suggestions?.suggestions ?? []).map((suggestion) => ({
      animateurId: suggestion.animateurId,
      nom: nomDuCandidat(etat, suggestion.animateurId),
      telephone:
        etat?.animateurs.find((animateur) => animateur.animateurId === suggestion.animateurId)
          ?.telephone ?? null,
      ameliore: compareDelta(suggestion.delta) === 'better',
      // Worth saying on the button: taking this seat adds to a day they are
      // already working, rather than filling an idle one.
      dejaDeService: dejaDeService(etat, suggestion.animateurId),
    }));
  }

  protected async chercherRemplacants(posteId: string): Promise<void> {
    this.rechercheEnCours.update((liste) => [...liste, posteId]);
    try {
      const suggestions = await this.jourJ.suggestions(posteId);
      this.suggestionsParPoste.update((par) => ({ ...par, [posteId]: suggestions }));
    } catch (error) {
      this.notifications.notify({
        title: $localize`:@@jourJ.suggestions.echec:Recherche impossible`,
        message: messageDe(error),
        variant: 'error',
      });
    } finally {
      this.rechercheEnCours.update((liste) =>
        liste.filter((identifiant) => identifiant !== posteId),
      );
    }
  }

  /**
   * « Ajouter une personne »: a walk-in volunteer. The ordinary fiche form (birth
   * date required, so the legal regime applies), then the same search as « Qui
   * peut tenir ce siège ? » — the person is placed by the same « Affecter », under
   * the same rules.
   */
  protected async addWalkIn(posteId: string): Promise<void> {
    const seat = this.trous().find((trou) => trou.posteId === posteId);
    const created = await firstValueFrom(
      this.dialog
        .open<AnimateurFormDialog, AnimateurFormData, boolean>(AnimateurFormDialog, {
          data: {
            animateur: null,
            competencesOuvertes: true,
            pour: seat ? `${seat.standNom} · ${seat.plage}` : undefined,
          },
          width: '44rem',
          maxWidth: '95vw',
          autoFocus: 'first-tabbable',
        })
        .afterClosed(),
    );
    if (created) {
      this.notifications.notify({
        title: $localize`:@@aujourdhui.ajouterPersonne.fait:Personne ajoutée`,
        message: $localize`:@@aujourdhui.ajouterPersonne.detail:Choisissez-la dans la liste pour lui donner le siège.`,
        variant: 'success',
      });
      // The new fiche has to be in the roster the candidates are named from.
      await this.recharger();
      await this.chercherRemplacants(posteId);
    }
  }

  /**
   * « Chercher plus loin »: the next batches of the ranked candidates, from
   * where the searches on this seat stopped and as many at once as the server
   * allows, merged into what was found — until somebody new is viable or the
   * pool is exhausted. One click, however many calls: the operator asked for
   * a replacement, not for the next page.
   */
  protected async searchFurther(posteId: string): Promise<void> {
    let courant = this.suggestionsDe(posteId);
    if (!courant) {
      return this.chercherRemplacants(posteId);
    }
    const foundBefore = courant.suggestions.length;
    this.rechercheEnCours.update((liste) => [...liste, posteId]);
    try {
      while (
        courant &&
        hasUnseenCandidates(courant) &&
        courant.suggestions.length === foundBefore
      ) {
        const suite: SuggestionsReparation = await this.jourJ.suggestions(
          posteId,
          nextBatch(courant),
        );
        const fusion: SuggestionsReparation = mergeSuggestions(courant, suite);
        this.suggestionsParPoste.update((par) => ({ ...par, [posteId]: fusion }));
        if (suite.candidatsEvalues === 0) {
          // The pool shrank since the last batch: nothing left to ask for.
          break;
        }
        courant = fusion;
      }
    } catch (error) {
      this.notifications.notify({
        title: $localize`:@@jourJ.suggestions.echec:Recherche impossible`,
        message: messageDe(error),
        variant: 'error',
      });
    } finally {
      this.rechercheEnCours.update((liste) =>
        liste.filter((identifiant) => identifiant !== posteId),
      );
    }
  }

  /**
   * One tap, one seat. Reuses the repair assistant's own write — the surgical
   * UPDATE that starts no solve and touches nothing else in the plan.
   */
  protected async affecter(posteId: string, animateurId: string): Promise<void> {
    this.affectationEnCours.set(posteId);
    try {
      await this.postesApi.applyRepair(posteId, animateurId);
      // Every list on screen was computed against the plan as it was a moment
      // ago. Keeping the others would let the same person be assigned twice on
      // the same hour: the write is a surgical UPDATE that checks locks and
      // nothing else, so a stale list is all it takes to create an overlap this
      // screen would never report. They are dropped, then searched again.
      const aRafraichir = Object.keys(this.suggestionsParPoste()).filter(
        (identifiant) => identifiant !== posteId,
      );
      this.suggestionsParPoste.set({});
      this.notifications.notify({
        title: $localize`:@@jourJ.affectation.faite:Siège pourvu`,
        message: $localize`:@@aujourdhui.affectation.detail:${nomDuCandidat(this.etat(), animateurId)}:nom: prend ce siège. Prévenez les personnes concernées depuis cet écran.`,
        messageJournal: $localize`:@@aujourdhui.affectation.detail.journal:${animateurId}:id: prend ce siège.`,
        variant: 'success',
      });
      await this.recharger();
      const trousRestants = new Set(this.trous().map((trou) => trou.posteId));
      await Promise.all(
        aRafraichir
          .filter((identifiant) => trousRestants.has(identifiant))
          .map((identifiant) => this.chercherRemplacants(identifiant)),
      );
    } catch (error) {
      this.notifications.notify({
        title: $localize`:@@jourJ.affectation.echec:Affectation refusée`,
        message: messageDe(error),
        variant: 'error',
        timeout: 0,
      });
    } finally {
      this.affectationEnCours.set(null);
    }
  }

  /* ----------------------- Warning the people moved ---------------------- */

  /**
   * « Prévenir les N personnes »: the targeted publication, to the people whose
   * schedule differs from what they received and to nobody else. Real mail,
   * so confirmed first.
   */
  protected async notifyConcerned(): Promise<void> {
    const cibles = this.aPrevenir();
    if (cibles.length === 0) {
      return;
    }
    const ok = await this.confirm.ask({
      title: this.prevenir(),
      message: $localize`:@@aujourdhui.prevenir.confirmation:Le plan publié change pour tout le monde : chaque espace affiche la nouvelle version. Seules ces personnes reçoivent un e-mail.`,
      confirmLabel: $localize`:@@aujourdhui.prevenir.envoyer:Envoyer`,
    });
    if (!ok) {
      return;
    }
    this.notifyBusy.set(true);
    try {
      const rapport = await this.jourJ.prevenir(cibles);
      this.notifications.notify(
        rapport.envoiLance
          ? { title: resumePublication(rapport).titre, variant: 'success' }
          : {
              title: $localize`:@@aujourdhui.prevenir.fait:${rapport.envoyes}:count: planning(s) envoyé(s)`,
              message: [...rapport.sansEmail, ...rapport.echecs].join(', '),
              messageJournal: $localize`:@@aujourdhui.prevenir.fait.journal:${rapport.sansEmail.length + rapport.echecs.length}:count: personne(s) non prévenue(s)`,
              variant:
                rapport.echecs.length > 0 || rapport.sansEmail.length > 0 ? 'warning' : 'success',
            },
      );
      await this.recharger();
    } catch (error) {
      // An inactive edition is told by the interceptor, once.
      if (isEditionInactive(error)) {
        return;
      }
      this.notifications.notify({
        title: $localize`:@@aujourdhui.prevenir.echec:Envoi impossible`,
        message: messageDe(error),
        variant: 'error',
        timeout: 0,
      });
    } finally {
      this.notifyBusy.set(false);
    }
  }
}

/** « 2 stands fermés à 15 h 00 »: a real plural, not « stand(s) ». */
function closedTitle(count: number, heure: string): string {
  return count === 1
    ? $localize`:@@aujourdhui.fermer.fait.un:1 stand fermé à ${heure}:heure:`
    : $localize`:@@aujourdhui.fermer.fait:${count}:count: stands fermés à ${heure}:heure:`;
}

/** « 3 sièges retirés, 1 coupé à l'heure. » */
function closedDetail(removed: number, cut: number): string {
  const retires =
    removed === 1
      ? $localize`:@@aujourdhui.fermer.retire.un:1 siège retiré`
      : $localize`:@@aujourdhui.fermer.retire:${removed}:count: sièges retirés`;
  const coupes =
    cut === 1
      ? $localize`:@@aujourdhui.fermer.coupe.un:1 coupé à l'heure`
      : $localize`:@@aujourdhui.fermer.coupe:${cut}:count: coupés à l'heure`;
  return `${retires}, ${coupes}.`;
}

/** Whether a name holds what is typed, ignoring case and accents. */
function matchesFilter(name: string, typed: string): boolean {
  const fold = (text: string) =>
    text
      .normalize('NFD')
      .replace(/\p{Diacritic}/gu, '')
      .toLowerCase();
  return fold(name).includes(fold(typed.trim()));
}

/** The readable half of whatever `ApiService` rejected with. */
function messageDe(error: unknown): string {
  return error instanceof Error && error.message
    ? error.message
    : $localize`:@@jourJ.erreur.inconnue:Erreur inattendue.`;
}

/** « Retard d'environ 30 minutes », else the closed-list reason, else nothing. */
function reasonLabel(signalement: SignalementJourJ): string {
  if (signalement.delayMinutes) {
    return lateLabel(signalement.delayMinutes);
  }
  return signalement.motif ? motifLabel(signalement.motif) : '';
}
