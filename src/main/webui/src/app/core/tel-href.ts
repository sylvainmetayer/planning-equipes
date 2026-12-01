// The one `tel:` address of the application, wherever a number is shown to be
// called: the RH contacts, the fiche, Aujourd'hui, Diffuser, the Siège panel, the stand's
// fiche, « Mon stand » and the espace. A number it refuses is shown as text, never as a link.

const MAX_DIGITS = 15;

/**
 * A `tel:` address from what a person typed: digits, and a `+` only when it leads.
 * `null` when no digit is left, or more than an international number holds (E.164: 15) —
 * two numbers typed in one box would otherwise dial a wrong one. The number is then shown
 * as text, never as a link.
 */
export function telHref(telephone: string): string | null {
  const digits = telephone.replace(/[^0-9]/g, '');
  if (!digits || digits.length > MAX_DIGITS) {
    return null;
  }
  return `tel:${telephone.trim().startsWith('+') ? '+' : ''}${digits}`;
}
