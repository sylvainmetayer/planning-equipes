// The event-day screen (issue #297): mark somebody absent, look for a
// replacement, hand the seat over.
//
// Every call here names identifiers only: it runs on a phone in an aisle, so
// `/api/jour-j/...` reads the persisted plan server-side rather than receiving
// it — one identifier on the wire, the same bounded cost.
//
// Applying a replacement deliberately reuses the assistant's existing write
// (`PostesApi.applyRepair`), which is the surgical
// UPDATE that starts no solve. There is no second write path.

import { Injectable, inject } from '@angular/core';
import {
  AbsenceMarquee,
  ClosureOutcome,
  ConfigurationSignalements,
  EtatJourJ,
  RapportPublication,
  ClosureState,
  SuggestionsReparation,
} from './models';
import { ApiService } from './api.service';
import { PlanningApi } from './api/planning-api';
import { EtatEditionStore } from './etat-edition.store';

@Injectable({ providedIn: 'root' })
export class JourJService {
  private readonly api = inject(ApiService);
  private readonly planningApi = inject(PlanningApi);
  private readonly etatEdition = inject(EtatEditionStore);

  /**
   * The whole screen in one answer. `date`/`heure` default server-side to today
   * and now: the reference moment comes back in the answer so the page states
   * the *server's* clock rather than the phone's.
   */
  etat(date?: string, heure?: string): Promise<EtatJourJ> {
    return this.api.get<EtatJourJ>(`/api/jour-j${query({ date, heure })}`);
  }

  /**
   * Saves the control-room sheet of one day (ADR 0144): the only PDF that prints phone numbers.
   * `date` defaults server-side to the day under way.
   */
  controlSheet(date?: string): Promise<string> {
    return this.api.downloadGetNamedByServer(
      `/api/jour-j/feuille-de-regie${query({ date })}`,
      'feuille-de-regie.pdf',
      'application/pdf',
    );
  }

  /**
   * The day joins the fiche's days off — `creneauId`, the Siège panel's shift,
   * only has to be one still ahead — and the seats it frees.
   */
  marquerAbsent(
    animateurId: string,
    raison: string,
    date?: string,
    heure?: string,
    creneauId?: number,
  ): Promise<AbsenceMarquee> {
    return this.api.post<AbsenceMarquee>(`/api/jour-j/absences${query({ date, heure })}`, {
      animateurId,
      raison: raison.trim() ? raison.trim() : null,
      creneauId: creneauId ?? null,
    });
  }

  /**
   * « Marquer absent et remplacer » on an absence reported from an espace
   * (issue #533): the absence marked, the report settled, the freed seats back.
   */
  traiterSignalement(signalementId: number): Promise<AbsenceMarquee> {
    return this.api.post<AbsenceMarquee>(
      `/api/jour-j/signalements/${signalementId}/traitement`,
      null,
    );
  }

  /** « Classer »: the report read and filed, nothing touched in the plan. */
  classerSignalement(signalementId: number): Promise<void> {
    return this.api.post<void>(`/api/jour-j/signalements/${signalementId}/classement`, null);
  }

  /** « Classer » a missing-person report from a stand lead: read, nothing else moves. */
  classerManque(manqueId: number): Promise<void> {
    return this.api.post<void>(`/api/jour-j/manques/${manqueId}/classement`, null);
  }

  /** Whether the edition offers « Je ne pourrai pas venir » to the espaces. */
  configurationSignalements(): Promise<ConfigurationSignalements> {
    return this.api.get<ConfigurationSignalements>('/api/jour-j/signalements/configuration');
  }

  /**
   * Offers the gesture to the espaces, or withdraws it: off, the espaces refuse
   * a report and what was already reported is hidden, there and on this screen.
   */
  configureSignalements(actifs: boolean): Promise<ConfigurationSignalements> {
    return this.api.put<ConfigurationSignalements>('/api/jour-j/signalements/configuration', {
      actifs,
    });
  }

  /** The stands closed from the screen for the rest of today, and who they freed. */
  fermetures(): Promise<ClosureState> {
    return this.api.get<ClosureState>('/api/jour-j/fermetures');
  }

  /**
   * « Fermer maintenant »: the stands close from this minute to the end of the
   * day — the seats ahead leave the plan, the one under way is cut — and the
   * people it frees come back, still free.
   */
  fermer(standIds: readonly string[], reason: string): Promise<ClosureOutcome> {
    return this.api.post<ClosureOutcome>('/api/jour-j/fermetures', {
      standIds,
      reason: reason.trim(),
    });
  }

  /** Reopens a stand closed from the screen; its seats are not handed back. */
  rouvrir(standId: string): Promise<void> {
    return this.api.delete(`/api/jour-j/fermetures/${encodeURIComponent(standId)}`);
  }

  /** Undoes an absence: one timeslot when `creneauId` is given, the whole day otherwise. */
  annulerAbsence(animateurId: string, date?: string, creneauId?: number): Promise<void> {
    const url = `/api/jour-j/absences/${encodeURIComponent(animateurId)}${query({
      date,
      creneauId: creneauId === undefined ? undefined : String(creneauId),
    })}`;
    return this.api.delete(url);
  }

  /**
   * Viable replacements for one seat, best impact first — the search the
   * Siège panel's « Simuler un changement » reads by a `GET` of `/api/postes`:
   * the persisted plan, prepared under the
   * edition's rules as the write that follows reads it. `lot` asks for the
   * next batch of the ranked candidates (« Chercher plus loin »).
   */
  suggestions(
    posteId: string,
    lot?: { depuis: number; plafond: number },
  ): Promise<SuggestionsReparation> {
    return this.api.post<SuggestionsReparation>(
      `/api/jour-j/postes/${encodeURIComponent(posteId)}/suggestions${query({
        plafond: lot === undefined ? undefined : String(lot.plafond),
        depuis: lot === undefined ? undefined : String(lot.depuis),
      })}`,
      null,
    );
  }

  /**
   * « Prévenir les N personnes »: the targeted publication of the Diffuser
   * screen, to the people whose schedule moved and to nobody else — the one
   * write path, never a mail of this screen's own.
   */
  async prevenir(animateurIds: readonly string[]): Promise<RapportPublication> {
    const rapport = await this.planningApi.publishTo(animateurIds);
    // The menu's Diffuser mark counts the people still to warn.
    void this.etatEdition.reload();
    return rapport;
  }
}

/** `?a=1&b=2` from the parameters that are actually set, or an empty string. */
function query(params: Record<string, string | undefined>): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== '') {
      search.set(key, value);
    }
  }
  const rendered = search.toString();
  return rendered ? `?${rendered}` : '';
}
