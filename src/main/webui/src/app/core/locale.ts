export type AppLocale = 'fr' | 'en';

const STORAGE_KEY = 'planning-equipes.locale';

/**
 * The language of the interface: the one chosen with the FR/EN button, which is stored; before any
 * choice, the browser's — English for an English browser, French for every other one, French being
 * the source language. A visitor who reads English no longer lands on a French sign-in page.
 */
export function getStoredLocale(): AppLocale {
  const stored = localStorage.getItem(STORAGE_KEY);
  if (stored === 'en' || stored === 'fr') {
    return stored;
  }
  return navigator.language?.toLowerCase().startsWith('en') ? 'en' : 'fr';
}

export function setStoredLocaleAndReload(locale: AppLocale): void {
  localStorage.setItem(STORAGE_KEY, locale);
  location.reload();
}

/**
 * Intl tag for the current UI locale, used for date/time formatting. British for English: day before
 * month and a 24-hour clock, where « 12/4/26, 11:09 AM » reads as two different days to two readers.
 */
export function intlLocale(): string {
  return getStoredLocale() === 'en' ? 'en-GB' : 'fr-FR';
}
