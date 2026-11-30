// The `/api/planning/*` endpoints, owned here and nowhere else.
//
// A page used to write the URL it called, so renaming a route was a grep over
// string literals in forty files (issue #392, B3). Each resource of the API now
// has one service that knows its paths and its return types; a page asks for
// the thing, not for the address. `scripts/check-api-paths.js` keeps it so.

import { Injectable, inject } from '@angular/core';
import { ApiService } from '../api.service';
import { dropEmpty } from './drop-empty';
import {
  ApercuPublication,
  PlannedPublicationView,
  ProgressionPublication,
  ScheduleRequest,
  EtatEnvois,
  ComparaisonSnapshots,
  CompteRenduEnvoi,
  HoursReading,
  HoursSource,
  PersistenceStatus,
  RapportEquite,
  RapportTypologies,
  PlanSnapshot,
  PlanningEvenement,
  RapportPublication,
  ResetSummary,
  ScenarioValidationResult,
  SolveInputs,
} from '../models';

@Injectable({ providedIn: 'root' })
export class PlanningApi {
  private readonly api = inject(ApiService);

  /** What the next solve will take into account, counted (`/api/solve/entrees`). */
  solveInputs(): Promise<SolveInputs> {
    return this.api.get<SolveInputs>('/api/solve/entrees');
  }

  /** How many seats the persisted plan holds — zero, and the next solve starts cold. */
  persistedCount(): Promise<PersistenceStatus> {
    return this.api.get<PersistenceStatus>('/api/planning/persisted/count');
  }

  /** The bundled scenario files an import can name. */
  scenarioNames(): Promise<string[]> {
    return this.api.get<string[]>('/api/planning/scenarios');
  }

  /** Downloads the current dataset as a scenario file; resolves to the sentence to show. */
  exportScenario(): Promise<string> {
    return this.api.downloadGet(
      '/api/planning/export-scenario',
      'scenario.yaml',
      'application/x-yaml',
    );
  }

  /** The global PDF, built server-side from the persisted planning. */
  exportGlobalPdf(): Promise<string> {
    return this.api.downloadGet(
      '/api/planning/export/pdf/global',
      'planning-global.pdf',
      'application/pdf',
    );
  }

  /** Every per-animateur document in one archive, built by the server from the persisted plan. */
  exportBundle(): Promise<string> {
    return this.api.downloadGet(
      '/api/planning/export/bundle/all',
      'planning.zip',
      'application/zip',
    );
  }

  /**
   * One double-sided A4 sheet per animateur, in one archive: the recto is a
   * calendar, the verso the teams and the places. Same content as the booklet
   * the espace hands out — one print per person instead of five, which is what
   * a mass print run wants.
   */
  exportFeuilles(): Promise<string> {
    return this.api.downloadGet(
      '/api/planning/export/pdf/all?feuille=true',
      'planning-feuilles.zip',
      'application/zip',
    );
  }

  /** One animateur's planning as PDF or ICS, from the planning the browser sends — what is exported is what is shown. */
  exportForAnimateur(
    format: 'pdf' | 'ics',
    animateurId: string,
    filename: string,
    planning: PlanningEvenement,
    contentType: string,
  ): Promise<string> {
    const url = `/api/planning/export/${format}/animateur/${encodeURIComponent(animateurId)}`;
    return this.api.downloadPost(url, filename, planning, contentType);
  }

  /** Mails one animateur their planning, built server-side from the persisted plan. */
  sendToAnimateur(animateurId: string): Promise<CompteRenduEnvoi> {
    return this.api.post<CompteRenduEnvoi>(
      `/api/planning/envoi/animateur/${encodeURIComponent(animateurId)}`,
      null,
    );
  }

  /**
   * Who a publication would reach, and what changes for them. The count of
   * mandatory breaches scores the plan again: only the publication panel asks for it.
   */
  publicationPreview(lastLook = false): Promise<ApercuPublication> {
    return this.api.get<ApercuPublication>(
      lastLook ? '/api/planning/publication?dernierRegard=true' : '/api/planning/publication',
    );
  }

  /**
   * Mails every animateur holding a seat — real mail to real people, confirmed
   * by the caller first. Nobody can be left out of it: to write to a few
   * people only, see {@link publishTo}.
   */
  publish(): Promise<RapportPublication> {
    return this.api.post<RapportPublication>('/api/planning/publication', {});
  }

  /**
   * A publication aimed at a few people — « Prévenir les 2 personnes » after an
   * échange or a replacement. Everybody else concerned is deferred, and comes
   * back in the next count.
   */
  publishTo(cibles: readonly string[]): Promise<RapportPublication> {
    return this.api.post<RapportPublication>('/api/planning/publication', {
      cibles,
    });
  }

  /** How far the publication under way got; read while it sends and on coming back. */
  publicationProgress(): Promise<ProgressionPublication> {
    return this.api.get<ProgressionPublication>('/api/planning/publication/progression');
  }

  /** The planned send of the edition (« Prévenir plus tard »): the latest one and its zone. */
  plannedPublication(): Promise<PlannedPublicationView> {
    return this.api.get<PlannedPublicationView>('/api/planning/publication/planifiee');
  }

  /**
   * Publishes now and plans the messages for `quand`, a wall-clock time of the
   * instance's zone. Planning again before it moves the one pending send.
   */
  schedulePublication(request: ScheduleRequest): Promise<PlannedPublicationView> {
    return this.api.post<PlannedPublicationView>('/api/planning/publication/planifiee', request);
  }

  /** Withdraws the pending send: the plan stays published, nobody is written to. */
  cancelPlannedPublication(): Promise<PlannedPublicationView> {
    return this.api.deleteReturning<PlannedPublicationView>('/api/planning/publication/planifiee');
  }

  /** « Envoyer maintenant »: carries the pending send out at once. */
  sendPlannedPublicationNow(): Promise<PlannedPublicationView> {
    return this.api.post<PlannedPublicationView>('/api/planning/publication/planifiee/envoi', {});
  }

  /** « Qui a reçu quelle version »: one line per person. Sends nothing. */
  deliveryState(): Promise<EtatEnvois> {
    return this.api.get<EtatEnvois>('/api/planning/publication/etat');
  }

  /** The review table as a CSV, read away from the screen. Sends nothing. */
  exportPublicationDiff(): Promise<string> {
    return this.api.downloadGet(
      '/api/planning/publication/export',
      'diff-publication.csv',
      'text/csv',
    );
  }

  /**
   * The hours report of a plan the server holds: `source` names it, and
   * without one the server reads the publication in force when there is one.
   */
  hoursReport(source: HoursSource | null = null): Promise<HoursReading> {
    const params = new URLSearchParams({ source: source ?? '' });
    dropEmpty(params);
    return this.api.get<HoursReading>(`/api/planning/hours?${params}`);
  }

  /** The payroll CSV of that same plan, its first line naming the plan and its date. */
  exportHours(source: HoursSource | null = null): Promise<string> {
    const params = new URLSearchParams({ source: source ?? '' });
    dropEmpty(params);
    return this.api.downloadGet(
      `/api/planning/hours/export?${params}`,
      'heures-planning.csv',
      'text/csv',
    );
  }

  /** The equity table of the persisted plan, under today's legal parameters — a read-out, never a solve. */
  equityReport(): Promise<RapportEquite> {
    return this.api.get<RapportEquite>('/api/planning/equite');
  }

  exportEquity(): Promise<string> {
    return this.api.downloadGet('/api/planning/equite/export', 'equite-planning.csv', 'text/csv');
  }

  /** The persisted plan read by typologie of jeu — a read-out, never a solve (issue #590). */
  typologiesReport(): Promise<RapportTypologies> {
    return this.api.get<RapportTypologies>('/api/planning/typologies');
  }

  /** Empties the current edition: stands, créneaux, animateurs, seats, ad hoc constraints. */
  reset(): Promise<ResetSummary> {
    return this.api.post<ResetSummary>('/api/planning/reset', {});
  }

  /** The snapshots of every edition — a variant of an edition is another edition. */
  comparableSnapshots(): Promise<PlanSnapshot[]> {
    return this.api.get<PlanSnapshot[]>('/api/planning/versions/comparables');
  }

  compareSnapshots(base: string, variante: string): Promise<ComparaisonSnapshots> {
    const params = new URLSearchParams({ base, variante });
    return this.api.get<ComparaisonSnapshots>(`/api/planning/versions/compare?${params}`);
  }

  /** Structural validation of a scenario file, without importing anything. */
  validateScenarioFile(yaml: string): Promise<ScenarioValidationResult> {
    return this.api.postRaw<ScenarioValidationResult>(
      '/api/reference-data/valider-scenario-fichier',
      yaml,
      'application/x-yaml',
    );
  }
}
