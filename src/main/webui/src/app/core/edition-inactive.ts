// The refusal of an outward action from an edition that is not the active one
// (ADR 0072), as the client words it. Kept out of any component: the buttons'
// note and the interceptor's safety net say the same sentence.

/** The `code` of the 409 the server answers an outward call from an inactive edition with. */
export const CODE_EDITION_INACTIVE = 'EDITION_INACTIVE';

/**
 * Called lazily (never at module scope): `$localize` needs the catalogue `main.ts` loads. Only an
 * administrator activates an edition: anybody else is sent to one.
 */
export function editionInactivePhrase(admin: boolean): string {
  return admin
    ? $localize`:@@edition.inactive.phrase:Cette édition n'est pas active : seule l'édition active publie et écrit aux animateurs. Activez-la sur la page Éditions.`
    : $localize`:@@edition.inactive.phraseAutre:Cette édition n'est pas active : seule l'édition active publie et écrit aux animateurs. Demandez à un administrateur de l'activer.`;
}

/**
 * Whether a caught value is that refusal. `editionInterceptor` has already told
 * the user, so the screen that sent the call says nothing more: one refusal,
 * one message.
 */
export function isEditionInactive(error: unknown): boolean {
  return (
    typeof error === 'object' &&
    error !== null &&
    (error as { code?: unknown }).code === CODE_EDITION_INACTIVE
  );
}
