// The `/api/animateurs/*` endpoints the pages call beyond the CRUD that
// `reference-crud.service.ts` already owns — see planning-api.ts for why the
// paths live here and not in the pages.

import { Injectable, inject } from '@angular/core';
import { ApiService } from '../api.service';
import {
  AnimateurProfile,
  Autorisation,
  AutorisationEnvoyee,
  AutorisationsMineur,
  TypeAutorisation,
  ContactsAnimateur,
  ConfirmationView,
  DayOff,
  ImportCsvDemande,
  ImportCsvRapport,
  PlacementSearch,
  RapportRelance,
  RapportSaisieCompetences,
  RelanceDemande,
  SaisieAnimateurCompetences,
  SyntheseConfirmations,
} from '../models';

@Injectable({ providedIn: 'root' })
export class AnimateursApi {
  private readonly api = inject(ApiService);

  /** Everything known about one animateur, on one page; 404 for an unknown id. */
  profile(animateurId: string): Promise<AnimateurProfile> {
    return this.api.get<AnimateurProfile>(
      `/api/animateurs/${encodeURIComponent(animateurId)}/fiche`,
    );
  }

  /** The person to warn about one animateur (and a minor's representative): read on request, journalled. */
  contacts(animateurId: string): Promise<ContactsAnimateur> {
    return this.api.get<ContactsAnimateur>(
      `/api/animateurs/${encodeURIComponent(animateurId)}/contacts`,
    );
  }

  /** Where the authorisations of a minor under 16 on the first day of the event stand; states and dates only. */
  autorisations(animateurId: string): Promise<AutorisationsMineur> {
    return this.api.get<AutorisationsMineur>(
      `/api/animateurs/${encodeURIComponent(animateurId)}/autorisations`,
    );
  }

  /** Writes one authorisation; « à demander » deletes its row. */
  saveAutorisation(
    animateurId: string,
    type: TypeAutorisation,
    demande: AutorisationEnvoyee,
  ): Promise<Autorisation> {
    return this.api.put<Autorisation>(
      `/api/animateurs/${encodeURIComponent(animateurId)}/autorisations/${type}`,
      demande,
    );
  }

  /** « Où la placer ? »: the empty seats this person fits, best score gain first. */
  placements(animateurId: string): Promise<PlacementSearch> {
    return this.api.get<PlacementSearch>(
      `/api/animateurs/${encodeURIComponent(animateurId)}/placements-possibles`,
    );
  }

  /**
   * « Indisponible ce jour » : the day written among the person's off days,
   * and their seats of that day in the persisted plan freed with it.
   */
  markDayOff(animateurId: string, date: string): Promise<DayOff> {
    return this.api.put<DayOff>(
      `/api/animateurs/${encodeURIComponent(animateurId)}/jours-indisponibles/${encodeURIComponent(date)}`,
      null,
    );
  }

  /** The same day made available again; no seat is handed back. */
  cancelDayOff(animateurId: string, date: string): Promise<void> {
    return this.api.delete(
      `/api/animateurs/${encodeURIComponent(animateurId)}/jours-indisponibles/${encodeURIComponent(date)}`,
    );
  }

  /** A new espace link for one animateur; the old one stops working at once. */
  regenerateToken(animateurId: string): Promise<void> {
    return this.api.post<void>(`/api/animateurs/${encodeURIComponent(animateurId)}/token`, null);
  }

  /**
   * Announces « Exporter les lignes affichées » before the browser saves the file: the
   * CSV is built on screen and never reaches the server, so this call is what
   * leaves the history its export line.
   */
  recordListExport(): Promise<void> {
    return this.api.post<void>('/api/animateurs/export-liste', null);
  }

  /** Who confirmed their planning, and when. */
  confirmations(): Promise<ConfirmationView[]> {
    return this.api.get<ConfirmationView[]>('/api/animateurs/confirmations');
  }

  /** The same answers in three numbers, next to the date of the last publication. */
  syntheseConfirmations(): Promise<SyntheseConfirmations> {
    return this.api.get<SyntheseConfirmations>('/api/animateurs/confirmations/synthese');
  }

  /** « Relancer maintenant »: sends the confirmation reminder to these animateurs, outside the nightly run. */
  remind(animateurIds: string[]): Promise<RapportRelance> {
    const demande: RelanceDemande = { animateurIds };
    return this.api.post<RapportRelance>('/api/animateurs/relances', demande);
  }

  downloadCsvExample(): Promise<string> {
    return this.api.downloadGet(
      '/api/animateurs/import-csv/exemple',
      'exemple-animateurs.csv',
      'text/csv',
    );
  }

  /** What the import would do, without writing anything. */
  analyseCsvImport(demande: ImportCsvDemande): Promise<ImportCsvRapport> {
    return this.api.post<ImportCsvRapport>('/api/animateurs/import-csv/analyse', demande);
  }

  applyCsvImport(demande: ImportCsvDemande): Promise<ImportCsvRapport> {
    return this.api.post<ImportCsvRapport>('/api/animateurs/import-csv', demande);
  }

  /** The competences grid as edited — only the animateurs that changed travel, each with their whole map. */
  saveCompetencesGrid(animateurs: SaisieAnimateurCompetences[]): Promise<RapportSaisieCompetences> {
    return this.api.put<RapportSaisieCompetences>('/api/animateurs/competences/grille', {
      animateurs,
    });
  }
}
