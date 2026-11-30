// The one `tel:` address of the application, wherever a number is shown to be
// called: the RH contacts, the fiche, Aujourd'hui and the Siège panel.

/**
 * A `tel:` address from what a person typed: digits, and a `+` only when it leads.
 * `null` when no digit is left — the number is then shown as text, never as a dead link.
 */
export function telHref(telephone: string): string | null {
  const digits = telephone.replace(/[^0-9]/g, '');
  if (!digits) {
    return null;
  }
  return `tel:${telephone.trim().startsWith('+') ? '+' : ''}${digits}`;
}
