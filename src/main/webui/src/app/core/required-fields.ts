// What a form does when it is sent incomplete. Its submit button stays live
// — a greyed button says that something is missing, never what — and the
// submit, refused, names the missing fields aloud and on screen, then puts
// the focus on the first one. A form adopts the rule by listing its required
// fields and calling `check()` at the head of its save.

import { LiveAnnouncer } from '@angular/cdk/a11y';
import { ElementRef, computed, inject, signal } from '@angular/core';

/** One required field of a form. */
export interface RequiredField {
  /** Its label, as the form shows it. */
  libelle: string;
  /** Still empty. */
  manquant: boolean;
  /** The `name` of its control, which receives the focus. */
  nom: string;
}

/** The sentence naming the missing fields; `null` when none is. */
export function phraseChampsManquants(champs: readonly RequiredField[]): string | null {
  const manquants = champs.filter((champ) => champ.manquant).map((champ) => champ.libelle);
  if (manquants.length === 0) {
    return null;
  }
  const liste = manquants.join(', ');
  return $localize`:@@champsRequis.manquants:À compléter : ${liste}:liste:.`;
}

/**
 * The rule, for one form. Built in a field initialiser of the form's component
 * (it injects the host element and the announcer).
 *
 * `autresErreurs` covers what the form already flags on its fields (a minimum
 * above a maximum, a malformed line): the submit then says so in one sentence
 * and goes to the first field marked invalid.
 */
export class RequiredFields {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly announcer = inject(LiveAnnouncer);
  /** Set by a refused submit: from then on the message follows the fields as they are filled. */
  private readonly refuse = signal(false);

  /** What the form shows next to its buttons once a submit was refused, `null` otherwise. */
  readonly message = computed(() => (this.refuse() ? this.phrase() : null));

  constructor(
    private readonly champs: () => readonly RequiredField[],
    private readonly autresErreurs: () => boolean = () => false,
  ) {}

  /** At the head of the save: answers whether the form may be sent, and says why not. */
  check(): boolean {
    const phrase = this.phrase();
    this.refuse.set(phrase !== null);
    if (phrase === null) {
      return true;
    }
    void this.announcer.announce(phrase, 'assertive');
    const premier = this.champs().find((champ) => champ.manquant);
    const target = premier
      ? this.host.nativeElement.querySelector<HTMLElement>(`[name="${premier.nom}"]`)
      : this.host.nativeElement.querySelector<HTMLElement>('[aria-invalid="true"], .field-error');
    if (target?.matches('.field-error')) {
      target.scrollIntoView?.({ block: 'center' });
    } else {
      target?.focus();
    }
    return false;
  }

  private phrase(): string | null {
    return (
      phraseChampsManquants(this.champs()) ??
      (this.autresErreurs()
        ? $localize`:@@champsRequis.erreurs:Corrigez ce que le formulaire signale.`
        : null)
    );
  }
}
