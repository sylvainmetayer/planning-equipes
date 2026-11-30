import { provideZonelessChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';
import { ApiError, CODE_MODIFICATION_CONCURRENTE } from '../../core/api.service';
import { EspaceAnimateurService } from '../../core/espace-animateur.service';
import {
  ContactsAnimateur,
  ContactsEnregistres,
  EspaceAnimateurView,
  TelephoneAnimateur,
} from '../../core/models';
import { fakeOf, provideFake } from '../../core/testing/fake';
import { EspaceContactsPage } from './espace-contacts-page';

describe('EspaceContactsPage', () => {
  function setup(
    contacts: () => Promise<ContactsAnimateur>,
    saveContacts: () => Promise<ContactsEnregistres> = () =>
      Promise.resolve({ contacts: { urgenceNom: 'Camille' }, avertissements: [] }),
    representantLegalAttendu = false,
    saveTelephone: (numero: TelephoneAnimateur) => Promise<TelephoneAnimateur> = (numero) =>
      Promise.resolve({ ...numero, modifieLe: '2026-11-25T10:05:00Z' }),
  ) {
    const view = signal({ representantLegalAttendu } as EspaceAnimateurView);
    const service = fakeOf<EspaceAnimateurService>({
      contacts,
      saveContacts,
      view,
      telephone: () =>
        Promise.resolve({ telephone: '06 11 22 33 44', modifieLe: '2026-11-25T10:00:00Z' }),
      saveTelephone,
    });
    TestBed.configureTestingModule({
      providers: [provideZonelessChangeDetection(), provideFake(EspaceAnimateurService, service)],
    });
    return service;
  }

  async function render() {
    const fixture = TestBed.createComponent(EspaceContactsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  const text = (fixture: { nativeElement: HTMLElement }) => fixture.nativeElement.textContent ?? '';

  it('loads my own contacts into the form', async () => {
    setup(() => Promise.resolve({ urgenceNom: 'Camille' }));
    const fixture = await render();
    expect(fixture.nativeElement.querySelector('input[name="urgenceNom"]').value).toBe('Camille');
  });

  it('asks a minor for a legal representative, and an adult only to keep or clear one', async () => {
    const champ = (fixture: { nativeElement: HTMLElement }) =>
      fixture.nativeElement.querySelector<HTMLInputElement>('input[name="representantNom"]');

    setup(() => Promise.resolve({}));
    const adulte = await render();
    expect(champ(adulte)).toBeNull();
    expect(text(adulte)).toContain("seule l'équipe d'organisation peut le lire");

    TestBed.resetTestingModule();
    setup(() => Promise.resolve({}), undefined, true);
    expect(champ(await render())).not.toBeNull();

    TestBed.resetTestingModule();
    setup(() => Promise.resolve({ representantNom: 'Paul' }));
    expect(champ(await render())?.value).toBe('Paul');
  });

  it('saves them, and says the warning for a minor without a representative', async () => {
    const service = setup(
      () => Promise.resolve({}),
      () =>
        Promise.resolve({
          contacts: { urgenceNom: 'Camille' },
          avertissements: [
            { type: 'MINEUR_SANS_REPRESENTANT', message: 'Représentant manquant', targets: [] },
          ],
        }),
    );
    const fixture = await render();
    fixture.nativeElement.querySelector('form').dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(service.saveContacts).toHaveBeenCalled();
    expect(text(fixture)).toContain('Représentant manquant');
    expect(text(fixture)).toContain('Vos contacts sont enregistrés');
  });

  it('shows a refusal instead of the confirmation', async () => {
    setup(
      () => Promise.resolve({}),
      () => Promise.reject(new Error('Numéro de téléphone invalide')),
    );
    const fixture = await render();
    fixture.nativeElement.querySelector('form').dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(text(fixture)).toContain('Numéro de téléphone invalide');
    expect(text(fixture)).not.toContain('Vos contacts sont enregistrés');
  });

  it('sends back the stamp it read, and the newer one after a refusal so a second save overwrites', async () => {
    let calls = 0;
    const service = setup(
      () => Promise.resolve({ urgenceNom: 'Camille', modifieLe: '2026-11-25T10:00:00Z' }),
      () => {
        calls++;
        return calls === 1
          ? Promise.reject(
              new ApiError(
                409,
                'conflict',
                'Ces contacts ont été modifiés par quelqu’un d’autre',
                CODE_MODIFICATION_CONCURRENTE,
                '2026-11-25T11:00:00Z',
              ),
            )
          : Promise.resolve({ contacts: { urgenceNom: 'Camille' }, avertissements: [] });
      },
    );
    const fixture = await render();
    const form = fixture.nativeElement.querySelector('form');
    form.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(text(fixture)).toContain('modifiés par quelqu’un d’autre');
    form.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(service.saveContacts).toHaveBeenNthCalledWith(
      1,
      expect.objectContaining({ modifieLe: '2026-11-25T10:00:00Z' }),
    );
    expect(service.saveContacts).toHaveBeenNthCalledWith(
      2,
      expect.objectContaining({ modifieLe: '2026-11-25T11:00:00Z' }),
    );
  });

  describe('« Mon numéro »', () => {
    const champ = (fixture: { nativeElement: HTMLElement }) =>
      fixture.nativeElement.querySelector<HTMLInputElement>('input[name="telephone"]')!;
    const submit = async (fixture: Awaited<ReturnType<typeof render>>) => {
      fixture.nativeElement.querySelectorAll('form')[1].dispatchEvent(new Event('submit'));
      await fixture.whenStable();
      fixture.detectChanges();
    };

    it('shows the number of the fiche beside the emergency contacts and saves it with its stamp', async () => {
      const service = setup(() => Promise.resolve({}));
      const fixture = await render();
      expect(champ(fixture).value).toBe('06 11 22 33 44');

      champ(fixture).value = '06 99 88 77 66';
      champ(fixture).dispatchEvent(new Event('input'));
      await submit(fixture);

      expect(service.saveTelephone).toHaveBeenCalledWith({
        telephone: '06 99 88 77 66',
        modifieLe: '2026-11-25T10:00:00Z',
      });
      expect(text(fixture)).toContain('Votre numéro est enregistré');
    });

    it('says the refusal of an invalid number, in its own place', async () => {
      setup(
        () => Promise.resolve({}),
        undefined,
        false,
        () => Promise.reject(new Error('Numéro de téléphone invalide')),
      );
      const fixture = await render();
      await submit(fixture);
      expect(text(fixture)).toContain('Numéro de téléphone invalide');
      expect(text(fixture)).not.toContain('Votre numéro est enregistré');
    });

    it('sends the newer stamp after a concurrent write, so the next save overwrites knowingly', async () => {
      let calls = 0;
      const service = setup(
        () => Promise.resolve({}),
        undefined,
        false,
        (numero) => {
          calls++;
          return calls === 1
            ? Promise.reject(
                new ApiError(
                  409,
                  'conflict',
                  'Fiche modifiée entre-temps',
                  CODE_MODIFICATION_CONCURRENTE,
                  '2026-11-25T11:00:00Z',
                ),
              )
            : Promise.resolve(numero);
        },
      );
      const fixture = await render();
      await submit(fixture);
      expect(text(fixture)).toContain('Fiche modifiée entre-temps');
      await submit(fixture);
      expect(service.saveTelephone).toHaveBeenNthCalledWith(
        2,
        expect.objectContaining({ modifieLe: '2026-11-25T11:00:00Z' }),
      );
    });
  });
});
