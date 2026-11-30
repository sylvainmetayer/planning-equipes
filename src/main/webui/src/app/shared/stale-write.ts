// The answer to a 409 `MODIFICATION_CONCURRENTE` (issue #362) for the screens
// that write without going through `ReferenceCrudService`: the instance's
// webhooks and the consignes. Same three-way dialog, same wording, so the user
// meets one behaviour wherever a row was written by another session.

import { ApiError } from '../core/api.service';
import { AnalysesApi } from '../core/api/analyses-api';
import { intlLocale } from '../core/locale';
import { EntreeHistorique } from '../core/models';
import { historiqueFiche, qui } from '../pages/historique/historique';
import { NotificationService } from '../core/notification.service';
import { ConfirmLink, ConfirmService } from './confirm-dialog';

/** « (dernière écriture le 06/09/2026 à 17:34) », in the reader's own time zone. */
export function quand(modifieLe: string | null): string {
  if (!modifieLe) {
    return '';
  }
  const moment = new Date(modifieLe).toLocaleString(intlLocale());
  return ' ' + $localize`:@@crud.concurrent.moment:(dernière écriture le ${moment}:moment:)`;
}

/**
 * Who wrote the fiche since the form loaded it, and which fields — by their
 * name, never their value: the last change the history keeps on that record.
 * An animateur who wrote it is named by id, as every message of the
 * application names one. Empty when the history says nothing.
 */
export function conflictSentence(entree: EntreeHistorique | undefined): string {
  if (!entree) {
    return '';
  }
  const auteur = entree.acteur === 'ANIMATEUR' ? (entree.acteurId ?? qui(entree)) : qui(entree);
  const moment = new Date(entree.survenuLe).toLocaleString(intlLocale());
  return entree.champs.length > 0
    ? $localize`:@@crud.concurrent.auteurChamps:Écrite par ${auteur}:auteur: le ${moment}:moment:, champs modifiés : ${entree.champs.join(', ')}:champs:.`
    : $localize`:@@crud.concurrent.auteur:Écrite par ${auteur}:auteur: le ${moment}:moment:.`;
}

/** The last change the history keeps on one fiche, worded by {@link conflictSentence}. */
export async function lastChange(
  analyses: Pick<AnalysesApi, 'actionHistory'>,
  entite: string,
  id: string,
): Promise<string> {
  const [entree] = await analyses.actionHistory({
    nature: 'donnees',
    auteur: null,
    entite,
    entiteId: id,
    depuis: null,
    jusqua: null,
    avant: null,
    limite: 1,
  });
  return conflictSentence(entree);
}

/** The link of the conflict dialog to the fiche's whole history, opened in another tab so the form stays as typed. */
export function historyLink(entite: string, id: string): ConfirmLink {
  return {
    route: '/parametres',
    queryParams: historiqueFiche(entite, id),
    libelle: $localize`:@@crud.concurrent.historique:Voir l'historique de la fiche`,
  };
}

/** What the user chose: send the write again without its precondition, reload, or neither. */
export type StaleChoice = 'overwrite' | 'reload' | 'dismiss';

/** True for the 409 that means « someone else wrote this row since you loaded it ». */
export function isStaleWrite(error: unknown): error is ApiError {
  return error instanceof ApiError && error.modificationConcurrente;
}

/**
 * Asks what to do about a stale write. Dismissing (Escape, the backdrop) is
 * neither of the two actions — « Recharger » throws away what the user typed,
 * so the gesture that means « I did not decide » must not perform it.
 */
export async function askStaleChoice(
  confirm: Pick<ConfirmService, 'askThreeWay'>,
  error: ApiError,
  fiche?: { detail: Promise<string>; lien: ConfirmLink },
): Promise<StaleChoice> {
  const choix = await confirm.askThreeWay({
    title: $localize`:@@crud.error.conflit:Modifiée entre-temps`,
    message: error.message + quand(error.modifieLe),
    detail: fiche?.detail,
    lien: fiche?.lien,
    confirmLabel: $localize`:@@crud.concurrent.overwrite:Écraser quand même`,
    cancelLabel: $localize`:@@crud.concurrent.reload:Actualiser`,
    danger: true,
  });
  if (choix === true) {
    return 'overwrite';
  }
  return choix === null ? 'dismiss' : 'reload';
}

/**
 * What follows a « Recharger »: nothing was written, and the user is told how
 * to carry their edit over — the form that keeps a draft offers it back on
 * the next opening.
 */
export function notifyStaleReloaded(
  notifications: Pick<NotificationService, 'notify'>,
  keepsDraft = false,
): void {
  notifications.notify({
    title: $localize`:@@crud.concurrent.reloaded:Fiche actualisée, vos modifications n'ont pas été enregistrées.`,
    message: keepsDraft
      ? $localize`:@@crud.concurrent.reloadedDraft:Rouvrez-la : votre saisie vous est proposée en brouillon.`
      : $localize`:@@crud.concurrent.reloadedHint:Rouvrez-la pour les reporter sur la version actuelle.`,
    variant: 'warning',
    timeout: 8000,
  });
}

/** What a write of a whole section of settings needs to answer a 409. */
export interface StaleSectionDeps {
  readonly confirm: Pick<ConfirmService, 'askThreeWay'>;
  readonly notifications: Pick<NotificationService, 'notify'>;
}

/**
 * Writes a section of the edition's parameters with the stamp the screen
 * loaded, and answers a stale 409 with the usual dialog.
 *
 * - « Écraser quand même » runs `write(true)`: the caller re-reads the section
 *   and sends the typed fields over it, without a stamp.
 * - « Recharger » runs `reload`, says nothing was saved, and returns `null`:
 *   the caller stops there.
 * - Dismissing the dialog rethrows the 409, which the caller shows as any
 *   refusal, the typed values kept.
 *
 * Any other error is the caller's.
 */
export async function writeOrAskStale<T>(
  deps: StaleSectionDeps,
  write: (overwrite: boolean) => Promise<T>,
  reload: () => Promise<void>,
): Promise<{ saved: T } | null> {
  try {
    return { saved: await write(false) };
  } catch (error) {
    if (!isStaleWrite(error)) {
      throw error;
    }
    const choice = await askStaleChoice(deps.confirm, error);
    if (choice === 'overwrite') {
      return { saved: await write(true) };
    }
    if (choice === 'reload') {
      await reload();
      deps.notifications.notify({
        title: $localize`:@@parametres.concurrent.reloaded:Paramètres actualisés, vos modifications n'ont pas été enregistrées.`,
        message: $localize`:@@parametres.concurrent.reloadedHint:Saisissez-les à nouveau sur la version actuelle.`,
        variant: 'warning',
        timeout: 8000,
      });
      return null;
    }
    throw error;
  }
}
