export type AppLocale = 'fr' | 'en';

const STORAGE_KEY = 'planning-equipes.locale';

export function getStoredLocale(): AppLocale {
  return localStorage.getItem(STORAGE_KEY) === 'en' ? 'en' : 'fr';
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
