import { ApiKey, ApiKeyRequest, ApiKeyRole, ApiKeyStatus } from '../../core/models';

/** The pure half of the named API keys card: wording and the request a draft becomes. */

export const API_KEY_ROLES: readonly ApiKeyRole[] = ['LECTEUR', 'ORGANISATEUR'];

export function apiKeyRoleLabel(role: ApiKeyRole): string {
  return role === 'LECTEUR'
    ? $localize`:@@cles.role.lecteur:Lecteur`
    : $localize`:@@cles.role.organisateur:Organisateur`;
}

/** What a role can do, in the words of the interface: the same rights as an account's. */
export function apiKeyRoleSentence(role: ApiKeyRole): string {
  return role === 'LECTEUR'
    ? $localize`:@@cles.role.lecteur.phrase:Lit tout ce que voit un organisateur dans ses éditions, sans rien modifier ni lancer de calcul.`
    : $localize`:@@cles.role.organisateur.phrase:Lit et modifie dans ses éditions, calculs compris ; jamais les réglages de l'instance.`;
}

export function apiKeyStatusLabel(statut: ApiKeyStatus): string {
  switch (statut) {
    case 'ACTIVE':
      return $localize`:@@cles.statut.active:En vigueur`;
    case 'EXPIREE':
      return $localize`:@@cles.statut.expiree:Expirée`;
    case 'REVOQUEE':
      return $localize`:@@cles.statut.revoquee:Révoquée`;
  }
}

/** What the form holds while it is being filled; `expiresOn` is a day (`YYYY-MM-DD`) or blank. */
export interface ApiKeyDraft {
  nom: string;
  role: ApiKeyRole;
  editions: string[];
  expiresOn: string;
}

/** A key needs a name and at least one edition: the server refuses the rest. */
export function draftComplete(draft: ApiKeyDraft): boolean {
  return draft.nom.trim() !== '' && draft.editions.length > 0;
}

/**
 * The request a draft becomes. A day chosen for the expiry means the end of
 * that day, in the browser's zone: a key « valid until the 30th » works on
 * the 30th.
 */
export function toDemande(draft: ApiKeyDraft): ApiKeyRequest {
  const jour = draft.expiresOn.trim();
  const fin = jour === '' ? null : new Date(`${jour}T23:59:59`);
  return {
    nom: draft.nom.trim(),
    role: draft.role,
    editions: draft.editions,
    expireLe: fin === null || Number.isNaN(fin.getTime()) ? null : fin.toISOString(),
  };
}

/** The keys to show first: the ones in force, then the others, newest first within each. */
export function sortKeys(keys: readonly ApiKey[]): ApiKey[] {
  const rang = (key: ApiKey) => (key.statut === 'ACTIVE' ? 0 : 1);
  return [...keys].sort((a, b) => rang(a) - rang(b) || b.creeLe.localeCompare(a.creeLe));
}
