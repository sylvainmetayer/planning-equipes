import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  signal,
  ViewEncapsulation,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute } from '@angular/router';
import { DisponibilitesApi } from '../../core/api/disponibilites-api';
import { SessionExpireeError } from '../../core/api.service';
import { errorMessage } from '../../core/error-message';
import {
  DeclarationAdminView,
  DestinatairesInvitation,
  TeammateRequestView,
} from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { SolverJobService } from '../../core/solver-job.service';
import { ConfirmService } from '../../shared/confirm-dialog';
import { GuichetEtat } from '../../shared/guichet-etat';
import { PromptDialog } from '../../shared/prompt-dialog';
import { keepViewInQueryParams } from '../../core/view-query-params';
import {
  DisponibilitesTab,
  PENDING,
  oldestFirst,
  readDisponibilitesTab,
  readPendingOnly,
} from './declarations-filter';
import { linkOptionsOf } from '../../core/warning-links';
import { EditionInactiveNote } from '../../shared/edition-inactive-note';
import { EditionStore } from '../../core/edition.store';
import { isEditionInactive } from '../../core/edition-inactive';

/**
 * Admin review of the self-service declarations (issue #291): one line of the
 * collection's state on top — it is configured on Paramètres › Édition (issue
 * #720) —, then two tabs chosen by `?onglet=` — the declarations of
 * availability, and the covoiturage requests (« Je viens avec… »), sent from
 * their own tab of the espace and decided one by one, never with a
 * declaration.
 *
 * <p>The decision is deliberately <b>all or nothing</b>: there is no way to
 * accept a day and drop another. Applying writes the whole proposal onto the
 * animateur's fiche through the same service the CRUD screen uses, which is
 * what makes the planning show as stale afterwards; refusing changes nothing
 * and sends back a reason the animateur reads in their espace.</p>
 */
@Component({
  selector: 'app-disponibilites-page',
  imports: [
    EditionInactiveNote,
    DatePipe,
    GuichetEtat,
    MatButtonModule,
    MatButtonToggleModule,
    MatCardModule,
    MatCheckboxModule,
    MatIconModule,
    MatProgressBarModule,
  ],
  templateUrl: './disponibilites-page.html',
  styleUrls: ['../../../styles/espace-disponibilites.css', '../../../styles/demandes.css'],
  // Global by design (AGENTS.md): loaded with the route, unscoped like the partial it was.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DisponibilitesPage implements OnInit {
  /** The edition worked in is not the active one: what reaches outside is refused (ADR 0072). */
  protected readonly editionInactive = inject(EditionStore).inactive;
  private readonly disponibilitesApi = inject(DisponibilitesApi);
  private readonly notifications = inject(NotificationService);
  private readonly confirm = inject(ConfirmService);
  private readonly dialog = inject(MatDialog);
  /**
   * « Appliquer » writes the fiche through the same service as the CRUD
   * screen, which a solve holding the edition refuses in 409: the buttons wait
   * for the solve instead of letting the confirmation find out afterwards.
   */
  protected readonly editingLocked = inject(SolverJobService).editingLocked;

  protected readonly chargement = signal(false);
  protected readonly declarations = signal<DeclarationAdminView[]>([]);
  protected readonly decisionEnCours = signal<string | null>(null);
  /** « Appliquer les N déclarations affichées » is running: every decision waits for it. */
  protected readonly batchRunning = signal(false);

  /** « Envoyer les liens » is offered while the window is open (read with the page, re-read on reload). */
  protected readonly openToday = signal(false);
  protected readonly destinataires = signal<DestinatairesInvitation>('NOT_YET_INVITED');
  protected readonly sending = signal(false);

  /**
   * « En attente seulement »: the declarations waiting for a decision — the
   * ones « À traiter aujourd'hui » counts — the oldest first, and the ones
   * already decided out of sight. `?statut=en-attente`, which is what the
   * home screen links to; unticking it is the reset.
   */
  protected readonly pendingOnly = signal(false);

  protected readonly pending = computed(() => {
    const pending = this.declarations().filter(
      (declaration) => declaration.statut === 'EN_ATTENTE',
    );
    return this.pendingOnly() ? oldestFirst(pending) : pending;
  });
  protected readonly decidees = computed(() =>
    this.declarations().filter((declaration) => declaration.statut !== 'EN_ATTENTE'),
  );

  /** Which tab is on screen; the declarations, the default, write nothing to the URL. */
  protected readonly tab = signal<DisponibilitesTab>('declarations');

  /** « Je viens avec… »: the covoiturage requests, sent and decided apart from the declarations. */
  protected readonly carpools = signal<TeammateRequestView[]>([]);
  protected readonly pendingCarpools = computed(() =>
    this.carpools().filter((carpool) => carpool.status === 'EN_ATTENTE'),
  );
  protected readonly decidedCarpools = computed(() =>
    this.carpools().filter((carpool) => carpool.status === 'VALIDEE'),
  );
  /**
   * The demands that carry « Annuler l'arrivée groupée »: one per validated
   * grouped arrival — the most recent of the demands validated against it —
   * since cancelling one cancels them all.
   */
  protected readonly cancellableCarpoolIds = computed(() => {
    const byGroup = new Map<string, string>();
    for (const carpool of this.carpools()) {
      if (
        carpool.status === 'VALIDEE' &&
        carpool.contrainteId &&
        !byGroup.has(carpool.contrainteId)
      ) {
        byGroup.set(carpool.contrainteId, carpool.id);
      }
    }
    return new Set(byGroup.values());
  });

  constructor() {
    const route = inject(ActivatedRoute);
    this.pendingOnly.set(readPendingOnly(route.snapshot.queryParamMap.get('statut')));
    // Followed rather than read once, like Paramètres: a link to this very
    // route with another `onglet` reuses the component.
    route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((params) => {
      this.tab.set(readDisponibilitesTab(params.get('onglet')));
    });
    keepViewInQueryParams(() => ({
      // A tab of Animateurs now: the declarations name the host's tab, never the bare address.
      onglet: this.tab() === 'declarations' ? 'disponibilites' : this.tab(),
      statut: this.pendingOnly() ? PENDING : null,
    }));
  }

  protected changeTab(tab: DisponibilitesTab): void {
    this.tab.set(tab);
  }

  ngOnInit(): void {
    void this.reload();
  }

  protected async reload(): Promise<void> {
    this.chargement.set(true);
    try {
      // The covoiturages are a tab of their own, read beside: without them
      // the declarations still read.
      void this.loadCarpools();
      void this.loadWindowState();
      this.declarations.set(await this.disponibilitesApi.declarations());
    } catch (error) {
      this.report(error);
    } finally {
      this.chargement.set(false);
    }
  }

  private async loadWindowState(): Promise<void> {
    try {
      // The server's verdict (its clock may be simulated), not the stored switch.
      this.openToday.set((await this.disponibilitesApi.configuration()).ouverteAujourdhui ?? false);
    } catch (error) {
      this.openToday.set(false);
      this.report(error);
    }
  }

  /**
   * Mails the espace links again, to the animateurs not yet invited or not yet
   * declared. The server is the one to refuse (window closed, inactive
   * edition); the report is the one the opening shows.
   */
  protected async sendLinks(): Promise<void> {
    const everyone = this.destinataires() === 'NOT_YET_DECLARED';
    const confirmed = await this.confirm.ask({
      title: $localize`:@@dispo.liens.confirmTitre:Envoyer les liens d'espace ?`,
      message: everyone
        ? $localize`:@@dispo.liens.confirmTous:Un e-mail va être envoyé à tous ceux qui n'ont pas déclaré. Un e-mail envoyé ne peut pas être rappelé.`
        : $localize`:@@dispo.liens.confirmNonInvites:Un e-mail va être envoyé à tous ceux qui ne sont pas encore invités. Un e-mail envoyé ne peut pas être rappelé.`,
      confirmLabel: $localize`:@@dispo.liens.envoyer:Envoyer les liens`,
    });
    if (!confirmed) {
      return;
    }
    this.sending.set(true);
    try {
      const report = await this.disponibilitesApi.sendLinks(this.destinataires());
      this.notifications.notify({
        title: $localize`:@@dispo.invitationNotif:${report.envoyes}:envoyes: invitation(s) envoyée(s).`,
        message:
          report.sansEmail.length + report.echecs.length === 0
            ? undefined
            : $localize`:@@dispo.invitationRestes:Sans adresse : ${report.sansEmail.join(', ')}:sansEmail:. Échecs : ${report.echecs.join(', ')}:echecs:.`,
        // Names stay on screen only: the persisted log stays until the next logout (site/src/docs/installer/rgpd.md §7).
        messageJournal:
          report.sansEmail.length + report.echecs.length === 0
            ? undefined
            : $localize`:@@dispo.invitationRestesJournal:Sans adresse : ${report.sansEmail.length}:sansEmail:. Échecs : ${report.echecs.length}:echecs:.`,
        variant: report.echecs.length > 0 ? 'error' : 'success',
        timeout: 8000,
      });
    } catch (error) {
      this.report(error);
      void this.loadWindowState();
    } finally {
      this.sending.set(false);
    }
  }

  private async loadCarpools(): Promise<void> {
    try {
      const carpools = await this.disponibilitesApi.carpools();
      this.carpools.set(Array.isArray(carpools) ? carpools : []);
    } catch {
      this.carpools.set([]);
    }
  }

  protected async apply(declaration: DeclarationAdminView): Promise<void> {
    const confirmed = await this.confirm.ask({
      title: $localize`:@@dispo.appliquerTitre:Appliquer la déclaration de ${declaration.animateurNom}:animateur: ?`,
      message: $localize`:@@dispo.appliquerMessage:${declaration.joursIndisponibles.length}:jours: jour(s) d'indisponibilité et ${declaration.souhaitsLabels.length}:souhaits: souhait(s) remplaceront le contenu de sa fiche. Le planning enregistré devra être régénéré.`,
      confirmLabel: $localize`:@@dispo.appliquerConfirm:Appliquer`,
    });
    if (!confirmed || this.solveStartedMeanwhile()) {
      return;
    }
    await this.decider(
      declaration,
      'application',
      null,
      $localize`:@@dispo.appliquee:Déclaration appliquée. Régénérez le planning depuis Planning › Calculer pour qu'il en tienne compte.`,
    );
  }

  /**
   * « Appliquer les N déclarations affichées »: the pending ones the page
   * shows, confirmed once on one summary, then applied one after the other —
   * the route decides one declaration, and a refusal of one never stops the
   * rest. The refused ones are named by their animateur's id, never by name:
   * every notification is copied into the browser's log (rgpd.md §7).
   */
  protected async applyAll(): Promise<void> {
    const batch = this.pending();
    if (batch.length === 0) {
      return;
    }
    const count = batch.length;
    const jours = batch.reduce((total, each) => total + each.joursIndisponibles.length, 0);
    const souhaits = batch.reduce((total, each) => total + each.souhaitsLabels.length, 0);
    const confirmed = await this.confirm.ask({
      title: $localize`:@@dispo.toutAppliquerTitre:Appliquer les ${count}:count: déclarations affichées ?`,
      message: $localize`:@@dispo.toutAppliquerMessage:${count}:personnes: personne(s), ${jours}:jours: jour(s) d'indisponibilité et ${souhaits}:souhaits: souhait(s) remplaceront le contenu de leurs fiches. Le planning enregistré devra être régénéré.`,
      confirmLabel: $localize`:@@dispo.toutAppliquerConfirm:Tout appliquer`,
    });
    if (!confirmed || this.solveStartedMeanwhile()) {
      return;
    }
    this.batchRunning.set(true);
    const echecs: string[] = [];
    try {
      for (const declaration of batch) {
        try {
          await this.disponibilitesApi.decide(declaration.id, 'application', null);
        } catch (error) {
          if (error instanceof SessionExpireeError) {
            throw error;
          }
          echecs.push(`${declaration.animateurId} : ${errorMessage(error)}`);
        }
      }
      const appliquees = count - echecs.length;
      this.notifications.notify(
        echecs.length === 0
          ? {
              title: $localize`:@@dispo.toutAppliquees:${appliquees}:count: déclaration(s) appliquée(s). Régénérez le planning depuis Planning › Calculer pour qu'il en tienne compte.`,
              variant: 'success',
              timeout: 8000,
            }
          : {
              title: $localize`:@@dispo.toutEchecs:${appliquees}:appliquees: déclaration(s) appliquée(s), ${echecs.length}:echecs: refusée(s).`,
              message: echecs.join(' · '),
              variant: 'error',
              timeout: 0,
            },
      );
    } catch (error) {
      this.report(error);
    } finally {
      this.batchRunning.set(false);
      await this.reload();
    }
  }

  protected async refuser(declaration: DeclarationAdminView): Promise<void> {
    const commentaire = await PromptDialog.ask(this.dialog, {
      title: $localize`:@@dispo.refuserTitre:Refuser la déclaration de ${declaration.animateurNom}:animateur:`,
      label: $localize`:@@dispo.refuserLabel:Motif du refus (lu par l'animateur dans son espace)`,
      confirmLabel: $localize`:@@dispo.refuserConfirm:Refuser`,
    });
    if (commentaire === null || this.solveStartedMeanwhile()) {
      return;
    }
    await this.decider(
      declaration,
      'refus',
      commentaire,
      $localize`:@@dispo.refusee:Déclaration refusée, les données restent inchangées.`,
    );
  }

  private async decider(
    declaration: DeclarationAdminView,
    action: 'application' | 'refus',
    commentaire: string | null,
    confirmation: string,
  ): Promise<void> {
    this.decisionEnCours.set(declaration.id);
    try {
      await this.disponibilitesApi.decide(declaration.id, action, commentaire);
      this.notifications.notify({ title: confirmation, variant: 'success', timeout: 5000 });
      await this.reload();
    } catch (error) {
      this.report(error);
    } finally {
      this.decisionEnCours.set(null);
    }
  }

  /**
   * « Valider l'arrivée groupée »: creates the `ARRIVEE_GROUPEE` exception
   * naming the car's members. Refused, with the server's sentence, when two of
   * them are declared incompatible.
   */
  protected async validateCarpool(carpool: TeammateRequestView): Promise<void> {
    const membres = this.membersLabel(carpool);
    const confirmed = await this.confirm.ask({
      title: $localize`:@@dispo.covoiturage.validerTitre:Valider l'arrivée groupée de ${membres}:membres: ?`,
      message: $localize`:@@dispo.covoiturage.validerMessage:Un ajustement « arrivée groupée » sera créé : mêmes jours, arrivées et départs à la tolérance près. Il s'annule ensuite depuis cet onglet.`,
      confirmLabel: $localize`:@@dispo.covoiturage.valider:Valider l'arrivée groupée`,
    });
    if (!confirmed || this.solveStartedMeanwhile()) {
      return;
    }
    this.decisionEnCours.set(carpool.id);
    try {
      const reponse = await this.disponibilitesApi.validateCarpool(carpool.id);
      const liens = linkOptionsOf(reponse.avertissements ?? []);
      this.notifications.notify({
        title: $localize`:@@dispo.covoiturage.validee:Arrivée groupée créée, ses membres sont prévenus. Régénérez le planning pour qu'il en tienne compte.`,
        message:
          (reponse.avertissements ?? []).map((avertissement) => avertissement.message).join(' ') ||
          undefined,
        variant: (reponse.avertissements ?? []).length > 0 ? 'warning' : 'success',
        // A notification carrying a link keeps the service's longer default.
        ...(liens.lien ? liens : { timeout: 8000 }),
      });
      await this.reload();
    } catch (error) {
      this.report(error);
    } finally {
      this.decisionEnCours.set(null);
    }
  }

  /**
   * « Écarter »: the request is deleted, with no other effect and no mail; the
   * animateur may send a new one while the collection is open. Nothing is
   * written to the referential, so a running solve does not block it.
   */
  protected async setCarpoolAside(carpool: TeammateRequestView): Promise<void> {
    const confirmed = await this.confirm.ask({
      title: $localize`:@@dispo.covoiturage.ecarterTitre:Écarter le covoiturage de ${this.membersLabel(carpool)}:membres: ?`,
      message: $localize`:@@dispo.covoiturage.ecarterMessage:La demande est supprimée, aucun ajustement n'est créé et personne n'est prévenu. Le demandeur peut en envoyer une nouvelle tant que la collecte est ouverte.`,
      confirmLabel: $localize`:@@dispo.covoiturage.ecarter:Écarter`,
    });
    if (!confirmed) {
      return;
    }
    this.decisionEnCours.set(carpool.id);
    try {
      await this.disponibilitesApi.setCarpoolAside(carpool.id);
      this.notifications.notify({
        title: $localize`:@@dispo.covoiturage.ecartee:Covoiturage écarté, rien n'a été créé.`,
        variant: 'success',
        timeout: 5000,
      });
      await this.reload();
    } catch (error) {
      this.report(error);
    } finally {
      this.decisionEnCours.set(null);
    }
  }

  /**
   * « Annuler l'arrivée groupée »: deletes the exception a validation created
   * or joined, and every demand validated against it. The one way to undo a
   * validated car: the Ajustements manuels screen refuses to touch it.
   */
  protected async cancelCarpool(carpool: TeammateRequestView): Promise<void> {
    const confirmed = await this.confirm.ask({
      title: $localize`:@@dispo.covoiturage.annulerTitre:Annuler l'arrivée groupée de ${this.membersLabel(carpool)}:membres: ?`,
      message: $localize`:@@dispo.covoiturage.annulerMessage:L'ajustement « arrivée groupée » est supprimé, ainsi que les demandes validées avec lui. Personne n'est prévenu par e-mail : prévenez le groupe vous-même.`,
      confirmLabel: $localize`:@@dispo.covoiturage.annuler:Annuler l'arrivée groupée`,
    });
    if (!confirmed || this.solveStartedMeanwhile()) {
      return;
    }
    this.decisionEnCours.set(carpool.id);
    try {
      await this.disponibilitesApi.cancelCarpool(carpool.id);
      this.notifications.notify({
        title: $localize`:@@dispo.covoiturage.annulee:Arrivée groupée annulée. Régénérez le planning pour qu'il en tienne compte.`,
        variant: 'success',
        timeout: 8000,
      });
      await this.reload();
    } catch (error) {
      this.report(error);
    } finally {
      this.decisionEnCours.set(null);
    }
  }

  protected membersLabel(carpool: TeammateRequestView): string {
    return carpool.members.map((membre) => membre.fullName).join(', ');
  }

  /**
   * A solve took the edition while the confirmation was open: said before
   * anything is sent, rather than by the 409 that would follow. A solve that
   * ended meanwhile lets the decision go through as usual.
   */
  private solveStartedMeanwhile(): boolean {
    if (!this.editingLocked()) {
      return false;
    }
    this.notifications.notify({
      title: $localize`:@@dispo.verrouDemarre:Un calcul vient de démarrer : rien n'a été envoyé. Décidez à la fin du calcul.`,
      variant: 'warning',
      timeout: 8000,
    });
    return true;
  }

  protected statutLabel(declaration: DeclarationAdminView): string {
    switch (declaration.statut) {
      case 'APPLIQUEE':
        return $localize`:@@dispo.statut.appliquee:Appliquée`;
      case 'REFUSEE':
        return $localize`:@@dispo.statut.refusee:Refusée`;
      default:
        return $localize`:@@dispo.statut.enAttente:En attente`;
    }
  }

  private report(error: unknown): void {
    // An inactive edition is told by the interceptor, once.
    if (isEditionInactive(error)) {
      return;
    }
    this.notifications.notify({
      title: $localize`:@@crud.error:Erreur`,
      message: errorMessage(error),
      variant: 'error',
    });
  }
}
