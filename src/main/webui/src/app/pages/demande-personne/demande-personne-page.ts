import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { DemandePersonneApi } from '../../core/api/demande-personne-api';
import { errorPrefix } from '../../core/error-message';
import { intlLocale } from '../../core/locale';
import {
  FicheRef,
  IdentityCheck,
  PersonCandidate,
  PersonOutcome,
  PersonPreview,
  PersonRequest,
  PreviewNote,
  RequesterKind,
  RowFate,
} from '../../core/models';
import { SessionStore } from '../../core/session.store';
import { ConfirmService } from '../../shared/confirm-dialog';
import { StatusMessage } from '../../shared/status-message';

/** The ways a requester's identity is checked, in the order the select lists them. */
export const IDENTITY_CHECKS: IdentityCheck[] = [
  'PIECE_IDENTITE',
  'COURRIEL_DEPUIS_ADRESSE_CONNUE',
  'CONNU_DE_L_ORGANISATION',
  'AUTRE_JUSTIFICATIF',
];

/** The identity of a set of fiches, whatever its order: what a preview is bound to. */
export function setKey(fiches: FicheRef[]): string {
  return (
    fiches
      .map(ficheKey)
      // An identity key: compared by code point, never by locale.
      .sort((a, b) => (a < b ? -1 : a > b ? 1 : 0))
      .join(',')
  );
}

/** The key a fiche is confirmed under: an edition and an id. */
export function ficheKey(fiche: FicheRef): string {
  return `${fiche.editionId}|${fiche.animateurId}`;
}

/**
 * « Demande d'une personne » (administrator only): answers a person who asks what the application
 * holds of them (GDPR article 15) or asks to be forgotten (article 17). Searched by address or
 * name edition by edition, the candidates are confirmed by the administrator — the same person has
 * a fiche per edition, perhaps under two spellings —, then the preview shows what each of the two
 * outcomes would touch and what neither can; the export, the anonymisation and the deletion all
 * wait for who asked and how their identity was checked, which the server records.
 */
@Component({
  selector: 'app-demande-personne-page',
  imports: [
    FormsModule,
    MatButtonModule,
    MatCardModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    StatusMessage,
  ],
  template: `
    <mat-card appearance="outlined" class="page-card">
      <mat-card-header>
        <h1 mat-card-title i18n="@@demandePersonne.title">Demande d'une personne</h1>
        <mat-card-subtitle i18n="@@demandePersonne.subtitle">
          Une personne demande ce que l'application détient d'elle (RGPD, article 15) ou à être effacée (article 17) : retrouvez ses fiches, voyez les deux issues, puis choisissez.
        </mat-card-subtitle>
      </mat-card-header>
      <mat-card-content>
        @if (session.known() && !session.isAdmin()) {
          <p class="hint" i18n="@@demandePersonne.admin">Cet écran est réservé aux administrateurs.</p>
        } @else {
          <p class="hint" i18n="@@demandePersonne.defaut">
            Ni l'anonymisation ni la suppression n'est choisie à votre place : vous décidez à chaque demande, après l'aperçu.
          </p>
        }
      </mat-card-content>
    </mat-card>

    <mat-card appearance="outlined" class="page-card">
      <mat-card-header>
        <h2 mat-card-title i18n="@@demandePersonne.recherche.title">1. Retrouver la personne</h2>
        <mat-card-subtitle i18n="@@demandePersonne.recherche.subtitle">
          Par adresse ou par nom, dans toutes les éditions. Une personne a une fiche par édition, parfois sous deux orthographes : cherchez-les toutes, la sélection est conservée.
        </mat-card-subtitle>
      </mat-card-header>
      <mat-card-content>
        <form class="form-grid form-after-subtitle" (ngSubmit)="search()">
          <mat-form-field appearance="outline">
            <mat-label i18n="@@demandePersonne.recherche.label">Adresse ou nom</mat-label>
            <input matInput name="requete" autocomplete="off" [ngModel]="query()" (ngModelChange)="query.set($event)" />
          </mat-form-field>
          <button matButton="filled" type="submit" [disabled]="busy() || query().trim().length < 3">
            <mat-icon>search</mat-icon>
            <ng-container i18n="@@demandePersonne.recherche.bouton">Chercher</ng-container>
          </button>
        </form>
        <app-status-message [text]="erreurRecherche()" tone="error" />
        @if (aCherche() && candidats().length === 0 && !erreurRecherche()) {
          <p class="empty-hint" i18n="@@demandePersonne.recherche.vide">Aucune fiche ne correspond.</p>
        }
        @if (candidats().length > 0) {
          <div class="table-wrapper">
          <table class="simple-table">
            <thead>
              <tr>
                <th scope="col"><span class="visually-hidden" i18n="@@demandePersonne.col.confirmer">Confirmer</span></th>
                <th scope="col" i18n="@@demandePersonne.col.edition">Édition</th>
                <th scope="col" i18n="@@demandePersonne.col.personne">Personne</th>
                <th scope="col" i18n="@@demandePersonne.col.adresse">Adresse</th>
                <th scope="col" i18n="@@demandePersonne.col.naissance">Naissance</th>
              </tr>
            </thead>
            <tbody>
              @for (candidat of candidats(); track keyOf(candidat)) {
                <tr>
                  <td>
                    <mat-checkbox [checked]="isConfirmed(candidat)" (change)="basculer(candidat)"
                      [attr.aria-label]="candidat.prenom + ' ' + candidat.nom + ' — ' + candidat.editionNom"></mat-checkbox>
                  </td>
                  <td>{{ candidat.editionNom }}</td>
                  <td>{{ candidat.prenom }} {{ candidat.nom }} ({{ candidat.animateurId }})</td>
                  <td>{{ candidat.email ?? '' }}</td>
                  <td>{{ candidat.dateNaissance }}</td>
                </tr>
              }
            </tbody>
          </table>
          </div>
        }
      </mat-card-content>
    </mat-card>

    <mat-card appearance="outlined" class="page-card">
      <mat-card-header>
        <h2 mat-card-title i18n="@@demandePersonne.confirmees.title">2. Fiches concernées par la demande</h2>
        <mat-card-subtitle i18n="@@demandePersonne.confirmees.subtitle">
          Seules les fiches confirmées ici sont lues, exportées, anonymisées ou supprimées.
        </mat-card-subtitle>
      </mat-card-header>
      <mat-card-content>
        @if (confirmees().length === 0) {
          <p class="empty-hint" i18n="@@demandePersonne.confirmees.vide">Aucune fiche confirmée : cochez-en dans les résultats de la recherche.</p>
        } @else {
          <ul>
            @for (fiche of confirmees(); track keyOf(fiche)) {
              <li>
                {{ fiche.editionNom }} — {{ fiche.prenom }} {{ fiche.nom }} ({{ fiche.animateurId }})
                <button matButton type="button" (click)="basculer(fiche)">
                  <mat-icon>close</mat-icon>
                  <ng-container i18n="@@demandePersonne.confirmees.retirer">Décocher</ng-container>
                </button>
              </li>
            }
          </ul>
        }
      </mat-card-content>
      <mat-card-actions class="card-actions">
        <button matButton="outlined" type="button" [disabled]="busy() || confirmees().length === 0" (click)="voirApercu()">
          <mat-icon>visibility</mat-icon>
          <ng-container i18n="@@demandePersonne.apercu.bouton">Voir ce que chaque issue toucherait</ng-container>
        </button>
      </mat-card-actions>
    </mat-card>

    @if (apercu(); as view) {
      <mat-card appearance="outlined" class="page-card" id="apercu-demande">
        <mat-card-header>
          <h2 mat-card-title i18n="@@demandePersonne.apercu.title">3. Ce que chaque issue toucherait</h2>
          <mat-card-subtitle i18n="@@demandePersonne.apercu.subtitle">
            Rien n'est modifié par cet aperçu. L'anonymisation garde la fiche, ses heures et les statistiques d'équité ; la suppression retire la personne.
          </mat-card-subtitle>
        </mat-card-header>
        <mat-card-content>
          @for (fiche of view.fiches; track keyOf(fiche)) {
            <h3>{{ fiche.editionNom }} — {{ fiche.prenom }} {{ fiche.nom }} ({{ fiche.animateurId }})</h3>
            <div class="table-wrapper">
            <table class="simple-table">
              <thead>
                <tr>
                  <th scope="col" i18n="@@demandePersonne.col.donnees">Données</th>
                  <th scope="col" i18n="@@demandePersonne.col.lignes">Lignes</th>
                  <th scope="col" i18n="@@demandePersonne.col.anonymiser">Si vous anonymisez</th>
                  <th scope="col" i18n="@@demandePersonne.col.supprimer">Si vous supprimez</th>
                </tr>
              </thead>
              <tbody>
                @for (ligne of fiche.lines; track ligne.table) {
                  <tr>
                    <td>{{ libelleTable(ligne.table) }}</td>
                    <td>{{ ligne.lignes }}</td>
                    <td>{{ libelleSort(ligne.anonymisation) }}</td>
                    <td>{{ libelleSort(ligne.suppression) }}</td>
                  </tr>
                }
              </tbody>
            </table>
            </div>
          }
          @if (view.copies.length > 0) {
            <h3 i18n="@@demandePersonne.copies.title">Copies avant vidage qui contiennent la personne</h3>
            <p i18n="@@demandePersonne.copies.texte">Supprimées dans les deux cas : une copie est un fichier complet, qu'on ne peut pas nettoyer à moitié.</p>
            <ul>
              @for (copie of view.copies; track copie.editionId + copie.id) {
                <li>{{ copie.editionId }} — {{ copie.origine }} — {{ quand(copie.creeLe) }}</li>
              }
            </ul>
          }
          <h3 i18n="@@demandePersonne.notes.anonymisation">À savoir si vous anonymisez</h3>
          <ul>
            @for (note of notesFor(view, 'ANONYMISATION'); track note.code) {
              <li>{{ noteText(note, view) }}</li>
            }
          </ul>
          <h3 i18n="@@demandePersonne.notes.suppression">À savoir si vous supprimez</h3>
          <ul>
            @for (note of notesFor(view, 'SUPPRESSION'); track note.code) {
              <li>{{ noteText(note, view) }}</li>
            }
          </ul>
          <h3 i18n="@@demandePersonne.notes.toutes">Ce qu'aucune issue ne peut atteindre</h3>
          <ul>
            @for (note of notesFor(view, 'TOUTES'); track note.code) {
              <li>{{ noteText(note, view) }}</li>
            }
          </ul>
        </mat-card-content>
      </mat-card>

    }

    @if (confirmees().length > 0) {
      <mat-card appearance="outlined" class="page-card">
        <mat-card-header>
          <h2 mat-card-title i18n="@@demandePersonne.demandeur.title">4. Qui demande, et comment l'identité a été vérifiée</h2>
          <mat-card-subtitle i18n="@@demandePersonne.demandeur.subtitle">
            Consigné au journal de conservation, sous forme de listes fermées : jamais un nom. Une demande pour un mineur peut venir de son représentant légal.
          </mat-card-subtitle>
        </mat-card-header>
        <mat-card-content>
          <form class="form-grid form-after-subtitle">
            <mat-form-field appearance="outline">
              <mat-label i18n="@@demandePersonne.demandeur.qui">Qui fait la demande</mat-label>
              <select matNativeControl name="demandeur" [ngModel]="demandeur()" (ngModelChange)="demandeur.set($event)">
                <option value="" i18n="@@demandePersonne.choisir">À choisir</option>
                <option value="PERSONNE" i18n="@@demandePersonne.demandeur.personne">La personne elle-même</option>
                <option value="REPRESENTANT_LEGAL" i18n="@@demandePersonne.demandeur.representant">Son représentant légal</option>
              </select>
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label i18n="@@demandePersonne.verification.label">Vérification de l'identité</mat-label>
              <select matNativeControl name="verification" [ngModel]="verification()" (ngModelChange)="verification.set($event)">
                <option value="" i18n="@@demandePersonne.choisir">À choisir</option>
                @for (mode of modes; track mode) {
                  <option [value]="mode">{{ libelleVerification(mode) }}</option>
                }
              </select>
            </mat-form-field>
          </form>
        </mat-card-content>
        <mat-card-actions class="card-actions">
          <button matButton="outlined" type="button" [disabled]="!peutAgir()" (click)="exporter()">
            <mat-icon>picture_as_pdf</mat-icon>
            <ng-container i18n="@@demandePersonne.exporter">Exporter en PDF</ng-container>
          </button>
          <button matButton="outlined" type="button" [disabled]="!peutDecider()" (click)="anonymiser()">
            <mat-icon>hide_source</mat-icon>
            <ng-container i18n="@@demandePersonne.anonymiser">Anonymiser</ng-container>
          </button>
          <button matButton="filled" type="button" [disabled]="!peutDecider()" (click)="erase()">
            <mat-icon>delete_forever</mat-icon>
            <ng-container i18n="@@demandePersonne.supprimer">Supprimer</ng-container>
          </button>
        </mat-card-actions>
        @if (!apercuMatches()) {
          <mat-card-content>
            <p class="hint" i18n="@@demandePersonne.apercuRequis">L'anonymisation et la suppression se choisissent après l'aperçu ci-dessus.</p>
          </mat-card-content>
        }
      </mat-card>
    }

    @if (erreur() || succes()) {
      <mat-card appearance="outlined" class="page-card">
        <mat-card-content>
          <app-status-message [text]="erreur()" tone="error" />
          <app-status-message [text]="succes()" tone="success" />
        </mat-card-content>
      </mat-card>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DemandePersonnePage {
  protected readonly session = inject(SessionStore);
  protected readonly modes = IDENTITY_CHECKS;

  protected readonly query = signal('');
  protected readonly candidats = signal<PersonCandidate[]>([]);
  protected readonly aCherche = signal(false);
  protected readonly erreurRecherche = signal('');
  protected readonly confirmees = signal<PersonCandidate[]>([]);
  protected readonly apercu = signal<PersonPreview | null>(null);
  protected readonly demandeur = signal<RequesterKind | ''>('');
  protected readonly verification = signal<IdentityCheck | ''>('');
  protected readonly busy = signal(false);
  protected readonly erreur = signal('');
  protected readonly succes = signal('');

  /** Who asked and how their identity was checked, both chosen: what the server insists on before any outcome. */
  protected readonly peutAgir = computed(
    () =>
      !this.busy() &&
      this.demandeur() !== '' &&
      this.verification() !== '' &&
      this.confirmees().length > 0,
  );

  /** The two outcomes are chosen once both have been seen: the preview is what the choice rests on. */
  protected readonly peutDecider = computed(() => this.peutAgir() && this.apercuMatches());

  /** Whether the preview shown was computed for exactly the confirmed set: nothing is decided on another. */
  protected readonly apercuMatches = computed(() => {
    const view = this.apercu();
    return view !== null && setKey(view.fiches) === setKey(this.confirmees());
  });

  private readonly api = inject(DemandePersonneApi);
  private readonly confirm = inject(ConfirmService);

  protected keyOf(fiche: FicheRef): string {
    return ficheKey(fiche);
  }

  protected isConfirmed(candidat: PersonCandidate): boolean {
    return this.confirmees().some((fiche) => ficheKey(fiche) === ficheKey(candidat));
  }

  /** Confirms or withdraws a fiche; a preview read for another set no longer describes the request. */
  protected basculer(fiche: PersonCandidate): void {
    const key = ficheKey(fiche);
    this.confirmees.update((liste) =>
      liste.some((existante) => ficheKey(existante) === key)
        ? liste.filter((existante) => ficheKey(existante) !== key)
        : [...liste, fiche],
    );
    this.apercu.set(null);
    this.succes.set('');
    this.erreur.set('');
  }

  protected async search(): Promise<void> {
    this.busy.set(true);
    this.erreurRecherche.set('');
    try {
      this.candidats.set(await this.api.candidates(this.query().trim()));
      this.aCherche.set(true);
    } catch (error) {
      this.candidats.set([]);
      this.erreurRecherche.set(errorPrefix(error));
    } finally {
      this.busy.set(false);
    }
  }

  protected async voirApercu(): Promise<void> {
    const key = setKey(this.confirmees());
    await this.run(async () => {
      const view = await this.api.preview(this.refs());
      // An answer for a set the administrator has changed since is dropped, not shown.
      if (key === setKey(this.confirmees())) {
        this.apercu.set(view);
      }
    });
  }

  protected async exporter(): Promise<void> {
    await this.run(async () => {
      this.succes.set(await this.api.exportPdf(this.fullRequest()));
    });
  }

  protected async anonymiser(): Promise<void> {
    const confirme = await this.confirm.ask({
      title: $localize`:@@demandePersonne.anonymiser.confirm.title:Anonymiser cette personne ?`,
      message: $localize`:@@demandePersonne.anonymiser.confirm.message:Les fiches confirmées restent, avec leurs heures, mais plus rien ne dit qui est la personne ; les copies avant vidage qui la contiennent sont supprimées. Cela ne se défait pas.`,
      confirmLabel: $localize`:@@demandePersonne.anonymiser:Anonymiser`,
      danger: true,
    });
    if (confirme) {
      await this.run(async () => {
        this.report(await this.api.anonymise(this.fullRequest()), false);
      });
    }
  }

  protected async erase(): Promise<void> {
    const confirme = await this.confirm.ask({
      title: $localize`:@@demandePersonne.supprimer.confirm.title:Supprimer cette personne ?`,
      message: $localize`:@@demandePersonne.supprimer.confirm.message:Les fiches confirmées et tout ce qui s'y rapporte sont supprimés, leurs places libérées, leurs verrous levés, et les copies avant vidage qui les contiennent supprimées. Cela ne se défait pas.`,
      confirmLabel: $localize`:@@demandePersonne.supprimer:Supprimer`,
      danger: true,
    });
    if (confirme) {
      await this.run(async () => {
        this.report(await this.api.erase(this.fullRequest()), true);
      });
    }
  }

  /** Every call of the page: busy while it runs, its failure worded, the previous result forgotten. */
  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.erreur.set('');
    this.succes.set('');
    try {
      await action();
    } catch (error) {
      this.erreur.set(errorPrefix(error));
    } finally {
      this.busy.set(false);
    }
  }

  private refs(): FicheRef[] {
    return this.confirmees().map(({ editionId, animateurId }) => ({ editionId, animateurId }));
  }

  private fullRequest(): PersonRequest {
    const demandeur = this.demandeur();
    const verification = this.verification();
    return {
      fiches: this.refs(),
      demandeur: demandeur === '' ? undefined : demandeur,
      verification: verification === '' ? undefined : verification,
    };
  }

  /** Says per edition what was done and what failed; a failed edition keeps the set so that a retry finishes it. */
  private report(issue: PersonOutcome, forget: boolean): void {
    this.succes.set(this.resume(issue));
    const failed = issue.editions.filter((edition) => edition.etat === 'FAILED');
    if (failed.length > 0) {
      const count = failed.length;
      const detail = failed
        .map((edition) => `${edition.editionId} : ${edition.refus ?? ''}`)
        .join(' ; ');
      this.erreur.set(
        $localize`:@@demandePersonne.echec:${count}:count: édition(s) en échec — ${detail}:detail:. Ce qui est fait le reste : relancez la demande pour finir.`,
      );
    } else if (forget) {
      this.confirmees.set([]);
      this.candidats.set([]);
    }
    this.apercu.set(null);
  }

  private resume(issue: PersonOutcome): string {
    const objets = issue.editions.reduce(
      (total, edition) => total + Object.values(edition.objets).reduce((a, b) => a + b, 0),
      0,
    );
    const copies = issue.copiesSupprimees;
    return $localize`:@@demandePersonne.resume:Fait : ${objets}:objets: lignes touchées dans ${issue.editions.length}:editions: édition(s), ${copies}:copies: copie(s) avant vidage supprimée(s). Une ligne par édition est inscrite au journal de conservation.`;
  }

  protected notesFor(apercu: PersonPreview, portee: string): PreviewNote[] {
    return apercu.notes.filter((note) => note.portee === portee);
  }

  protected noteText(note: PreviewNote, apercu: PersonPreview): string {
    switch (note.code) {
      case 'BIRTH_DATE_KEPT':
        return $localize`:@@demandePersonne.note.naissance:La date de naissance est conservée telle quelle : elle décide du régime mineur ou majeur du planning.`;
      case 'SEATS_EMPTIED_LOCKS_LIFTED':
        return $localize`:@@demandePersonne.note.places:Les places tenues par la personne sont vidées et ses verrous levés ; elle est aussi retirée des versions du planning et des destinataires des publications.`;
      case 'NIGHTLY_DUMPS': {
        const count = apercu.dumpsConserves;
        return $localize`:@@demandePersonne.note.dumps:Les sauvegardes de nuit gardent la personne jusqu'à leur rotation (${count}:nombre: sauvegardes conservées) : on ne les modifie pas.`;
      }
      case 'DOWNLOADED_PAPERS':
        return $localize`:@@demandePersonne.note.papiers:Les papiers, archives et courriels déjà téléchargés ou envoyés sont hors d'atteinte.`;
      case 'FREE_TEXT_NOT_ATTRIBUTABLE':
        return $localize`:@@demandePersonne.note.texteLibre:Les textes libres de l'organisation (notes de siège, commentaires de relecture, libellés de versions) ne sont pas rattachés à une personne : ni cherchés, ni modifiés.`;
      default:
        return note.code;
    }
  }

  protected libelleSort(sort: RowFate): string {
    switch (sort) {
      case 'KEPT':
        return $localize`:@@demandePersonne.sort.gardee:Conservée`;
      case 'REDACTED':
        return $localize`:@@demandePersonne.sort.videe:Vidée de ce qui identifie`;
      case 'REMOVED':
        return $localize`:@@demandePersonne.sort.supprimee:Supprimée`;
      case 'EMPTIED':
        return $localize`:@@demandePersonne.sort.retiree:La personne en est retirée`;
    }
  }

  protected libelleVerification(mode: IdentityCheck): string {
    switch (mode) {
      case 'PIECE_IDENTITE':
        return $localize`:@@demandePersonne.verification.piece:Pièce d'identité vérifiée`;
      case 'COURRIEL_DEPUIS_ADRESSE_CONNUE':
        return $localize`:@@demandePersonne.verification.courriel:Demande reçue depuis l'adresse connue de la fiche`;
      case 'CONNU_DE_L_ORGANISATION':
        return $localize`:@@demandePersonne.verification.connu:Personne connue de l'organisation, vérifiée en direct`;
      case 'AUTRE_JUSTIFICATIF':
        return $localize`:@@demandePersonne.verification.autre:Autre justificatif`;
    }
  }

  protected quand(iso: string): string {
    return new Date(iso).toLocaleString(intlLocale(), { dateStyle: 'medium', timeStyle: 'short' });
  }

  protected libelleTable(table: string): string {
    switch (table) {
      case 'animateur':
        return $localize`:@@demandePersonne.table.animateur:Fiche (identité, adresse, téléphone, jetons)`;
      case 'animateur_contact':
        return $localize`:@@demandePersonne.table.animateurContact:Contacts d'urgence et représentant`;
      case 'animateur_competence':
        return $localize`:@@demandePersonne.table.animateurCompetence:Compétences`;
      case 'animateur_souhait':
        return $localize`:@@demandePersonne.table.animateurSouhait:Souhaits de catégories`;
      case 'animateur_jour_indispo':
        return $localize`:@@demandePersonne.table.animateurJourIndispo:Jours d'indisponibilité`;
      case 'poste_affectation':
        return $localize`:@@demandePersonne.table.posteAffectation:Places tenues dans le planning`;
      case 'verrouillage_planning':
        return $localize`:@@demandePersonne.table.verrouillagePlanning:Verrouillages`;
      case 'contrainte_ad_hoc':
        return $localize`:@@demandePersonne.table.contrainteAdHoc:Ajustements manuels qui la nomment`;
      case 'contrainte_animateur':
        return $localize`:@@demandePersonne.table.contrainteAnimateur:Lien avec ces ajustements`;
      case 'demande_echange':
        return $localize`:@@demandePersonne.table.demandeEchange:Demandes d'échange`;
      case 'declaration_disponibilite':
        return $localize`:@@demandePersonne.table.declarationDisponibilite:Déclarations de disponibilité`;
      case 'declaration_coequipier':
        return $localize`:@@demandePersonne.table.declarationCoequipier:Demandes d'arriver avec des coéquipiers`;
      case 'signalement_absence':
        return $localize`:@@demandePersonne.table.signalementAbsence:Signalements d'empêchement`;
      case 'fermeture_stand_liberee':
        return $localize`:@@demandePersonne.table.fermetureStandLiberee:Personnes libérées par la fermeture d'un stand`;
      case 'confirmation_planning':
        return $localize`:@@demandePersonne.table.confirmationPlanning:Confirmations du planning`;
      case 'envoi_mail':
        return $localize`:@@demandePersonne.table.envoiMail:Courriels envoyés`;
      case 'envoi_planning':
        return $localize`:@@demandePersonne.table.envoiPlanning:Envois du planning`;
      case 'envoi_push':
        return $localize`:@@demandePersonne.table.envoiPush:Notifications poussées envoyées`;
      case 'message_equipe_destinataire':
        return $localize`:@@demandePersonne.table.messageEquipeDestinataire:Messages à l'équipe reçus`;
      case 'abonnement_push':
        return $localize`:@@demandePersonne.table.abonnementPush:Appareils abonnés aux notifications`;
      case 'espace_acces':
        return $localize`:@@demandePersonne.table.espaceAcces:Codes d'accès à l'espace`;
      case 'espace_session':
        return $localize`:@@demandePersonne.table.espaceSession:Sessions de l'espace`;
      case 'notification_planifiee':
        return $localize`:@@demandePersonne.table.notificationPlanifiee:Alertes qui la concernent`;
      case 'publication_destinataire':
        return $localize`:@@demandePersonne.table.publicationDestinataire:Destinataires des publications`;
      case 'publication_planifiee':
        return $localize`:@@demandePersonne.table.publicationPlanifiee:Publications planifiées qui la visent`;
      case 'version_plan':
        return $localize`:@@demandePersonne.table.versionPlan:Versions du planning où elle figure`;
      case 'journal_action':
        return $localize`:@@demandePersonne.table.journalAction:Journal des actions`;
      case 'sauvegarde_avant_vidage':
        return $localize`:@@demandePersonne.table.sauvegardeAvantVidage:Copies avant vidage qui la contiennent`;
      default:
        return table;
    }
  }
}
