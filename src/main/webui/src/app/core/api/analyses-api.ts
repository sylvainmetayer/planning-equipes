// The read-only analyses the screens draw: breaks, staffing, fragility, the
// bench, the KPI history, the action history, the alerts — and the two
// referentials read for their labels only (the CRUD is the store's).

import { Injectable, inject } from '@angular/core';
import { ApiService } from '../api.service';
import { dropEmpty } from './drop-empty';
import {
  AlerteView,
  BancDeTouche,
  ChangementsDonnees,
  FichesHistorique,
  AdminLoginView,
  Emplacement,
  ActionHistorique,
  AuteursHistorique,
  EntreeHistorique,
  KpiHistoriqueEntry,
  ModeMarge,
  PlanFormation,
  GroupedArrivalReport,
  WalkSequenceReport,
  RapportFragilite,
  RapportMarge,
  RapportIntendance,
  RapportPauses,
  RapportTension,
  StaffingSummary,
  StaffingVerification,
  Hypothesis,
  StaffingSimulation,
  StaffingHistory,
  DemandeVerification,
  TypologieItem,
  WithdrawalSimulation,
} from '../models';

/**
 * The query of one page of the history: the server-side filters, and the
 * cursor — the id of the last line already shown — when it is a next page.
 */
export interface HistoryQuery {
  nature: 'exports' | 'donnees' | 'regles' | null;
  auteur: string | null;
  /** One fiche's whole history: what the lines bore upon (`ANIMATEUR`, `CRENEAU`, `PLANNING`…) and which one. */
  entite?: string | null;
  entiteId?: string | null;
  depuis: string | null;
  jusqua: string | null;
  avant: number | null;
  limite: number;
}

@Injectable({ providedIn: 'root' })
export class AnalysesApi {
  private readonly api = inject(ApiService);

  breaks(): Promise<RapportPauses> {
    return this.api.get<RapportPauses>('/api/pauses');
  }

  /** The tight walks between two consecutive seats of the persisted plan. */
  walks(): Promise<WalkSequenceReport> {
    return this.api.get<WalkSequenceReport>('/api/planning/enchainements');
  }

  /** The grouped arrivals (covoiturages) of the persisted plan, day by day. */
  groupedArrivals(): Promise<GroupedArrivalReport> {
    return this.api.get<GroupedArrivalReport>('/api/planning/arrivees-groupees');
  }

  /**
   * The same meal breaks, counted rather than named: how many people are out,
   * per half-hour and per emplacement (issue #598).
   */
  intendance(): Promise<RapportIntendance> {
    return this.api.get<RapportIntendance>('/api/pauses/intendance');
  }

  /** The same list as a flat CSV, because it leaves the tool for the intendance. */
  exportIntendance(): Promise<string> {
    return this.api.downloadGet(
      '/api/pauses/intendance/export',
      'intendance-repas.csv',
      'text/csv',
    );
  }

  staffing(): Promise<StaffingSummary> {
    return this.api.get<StaffingSummary>('/api/staffing');
  }

  /**
   * Starts a check; a `null` figure leaves it to the server — the floor less
   * the minors, no minor, the time a solve of the edition gets.
   */
  verifyStaffing(demande: DemandeVerification): Promise<StaffingVerification> {
    return this.api.post<StaffingVerification>('/api/staffing/verification', demande);
  }

  /** The need against the past editions: categories less well staffed than before, the absence margin. */
  staffingHistory(): Promise<StaffingHistory> {
    return this.api.get<StaffingHistory>('/api/staffing/historique');
  }

  /** The bounds under « Et si… » hypotheses, each alone and together; computes, writes nothing. */
  simulateStaffing(hypotheses: readonly Hypothesis[]): Promise<StaffingSimulation> {
    return this.api.post<StaffingSimulation>('/api/staffing/simulation', hypotheses);
  }

  /** The edition's last check, running or finished; `null` when none was run (204). */
  async staffingVerification(): Promise<StaffingVerification | null> {
    const response = await this.api.getResponse<StaffingVerification>('/api/staffing/verification');
    return response.status === 204 ? null : response.body;
  }

  fragility(): Promise<RapportFragilite> {
    return this.api.get<RapportFragilite>('/api/fragilite');
  }

  /** Random withdrawals on the persisted plan; `taux` from 0 to 1. */
  withdrawals(taux: number, graine: number, tirages: number): Promise<WithdrawalSimulation> {
    return this.api.get<WithdrawalSimulation>(
      `/api/fragilite/desistements?taux=${taux}&graine=${graine}&tirages=${tirages}`,
    );
  }

  /** Who to train, typologie by typologie — the « À former » tab. */
  trainingPlan(): Promise<PlanFormation> {
    return this.api.get<PlanFormation>('/api/formation');
  }

  /** The same tab as a CSV, names included, like the Équité export. */
  exportTrainingPlan(): Promise<string> {
    return this.api.downloadGet('/api/formation/export', 'plan-formation.csv', 'text/csv');
  }

  /**
   * Day × timeslot margin. `avant` reads the seats a solve would have to fill,
   * `apres` the plan already persisted.
   */
  margin(mode: ModeMarge): Promise<RapportMarge> {
    return this.api.get<RapportMarge>(`/api/marge?mode=${mode === 'APRES' ? 'apres' : 'avant'}`);
  }

  /** The « après » margin crossed with the fragility of the same plan, cell by cell. */
  tension(): Promise<RapportTension> {
    return this.api.get<RapportTension>('/api/marge/tension');
  }

  /**
   * Who could hold a seat: on one créneau, or across the day when none is
   * named; narrowed to a stand when one is, and to the very seat when
   * `posteId` names it — what the Siège panel asks.
   */
  bench(
    creneauId: number | string | null,
    standId: string | null,
    posteId: string | null = null,
  ): Promise<BancDeTouche> {
    const chemin = creneauId === null ? '/api/banc-de-touche' : `/api/banc-de-touche/${creneauId}`;
    // Both keys spelled out, always: that is what lets `check-api-contract`
    // confront them with the contract. The server reads a blank one as absent.
    const standParam = encodeURIComponent(standId ?? '');
    const posteParam = encodeURIComponent(posteId ?? '');
    return this.api.get<BancDeTouche>(`${chemin}?standId=${standParam}&posteId=${posteParam}`);
  }

  kpiHistory(): Promise<KpiHistoriqueEntry[]> {
    return this.api.get<KpiHistoriqueEntry[]>('/api/mesures-edition/indicateurs');
  }

  deleteKpiEntry(entryId: number | string): Promise<void> {
    return this.api.delete(`/api/mesures-edition/indicateurs/${entryId}`);
  }

  /**
   * One page of the edition's history, newest first. `nature`, the period
   * (`depuis` exclusive, `jusqua` inclusive) and the cursor `avant` — the id
   * of the last line shown — are applied by the server, over the whole
   * retention rather than over the last page of every kind.
   */
  actionHistory(query: HistoryQuery): Promise<EntreeHistorique[]> {
    const params = new URLSearchParams({
      nature: query.nature ?? '',
      auteur: query.auteur ?? '',
      entite: query.entite ?? '',
      entiteId: query.entiteId ?? '',
      depuis: query.depuis ?? '',
      jusqua: query.jusqua ?? '',
      avant: query.avant === null ? '' : `${query.avant}`,
      limite: `${query.limite}`,
    });
    dropEmpty(params);
    return this.api.get<EntreeHistorique[]>(`/api/historique?${params}`);
  }

  /**
   * One page of the admin logins of the instance, newest first — the same
   * whatever edition is selected; `avant` is the id of the last line shown.
   */
  loginJournal(avant: number | null, limite: number): Promise<AdminLoginView[]> {
    const params = new URLSearchParams({
      avant: avant === null ? '' : `${avant}`,
      limite: `${limite}`,
    });
    dropEmpty(params);
    return this.api.get<AdminLoginView[]>(`/api/historique/connexions?${params}`);
  }

  /** The edition's history over the period as a CSV (administrator only): `depuis` exclusive, `jusqua` inclusive. */
  exportActionHistory(depuis: string, jusqua: string): Promise<string> {
    const params = new URLSearchParams({ depuis, jusqua });
    dropEmpty(params);
    return this.api.downloadGet(
      `/api/historique/export?${params}`,
      'historique-des-actions.csv',
      'text/csv',
    );
  }

  /** The admin logins of the instance as a CSV (administrator only); the address is truncated by the server. */
  exportLoginJournal(): Promise<string> {
    return this.api.downloadGet(
      '/api/historique/connexions/export',
      'journal-des-connexions.csv',
      'text/csv',
    );
  }

  /** Who wrote the lines of the edition, and since when an author can be believed. */
  historyAuthors(): Promise<AuteursHistorique> {
    return this.api.get<AuteursHistorique>('/api/historique/auteurs');
  }

  /** The inventory of actions, with the server's classification of each. */
  actionInventory(): Promise<ActionHistorique[]> {
    return this.api.get<ActionHistorique[]>('/api/historique/actions');
  }

  /**
   * What changed in the problem since `depuis` — how many, of what kind, and
   * the most recent lines. Read by the solver screen to say what moved under
   * its « données modifiées depuis cette résolution » hint.
   */
  changesSince(depuis: string): Promise<ChangementsDonnees> {
    return this.api.get<ChangementsDonnees>(
      `/api/historique/changements?depuis=${encodeURIComponent(depuis)}`,
    );
  }

  /** The data changes of `]depuis ; jusqua]` grouped by fiche, by the database; both bounds optional. */
  changedFiches(depuis: string, jusqua: string): Promise<FichesHistorique> {
    const params = new URLSearchParams({ depuis, jusqua });
    dropEmpty(params);
    return this.api.get<FichesHistorique>(`/api/historique/fiches?${params}`);
  }

  alerts(): Promise<AlerteView[]> {
    return this.api.get<AlerteView[]>('/api/alertes');
  }

  /** Labels only: a screen that cannot read them degrades its chips to raw ids. */
  typologies(): Promise<TypologieItem[]> {
    return this.api.get<TypologieItem[]>('/api/typologies');
  }

  emplacements(): Promise<Emplacement[]> {
    return this.api.get<Emplacement[]>('/api/emplacements');
  }
}
