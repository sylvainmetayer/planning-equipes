// The two tabs of the Débogage page: where each card lives, what the address
// says, and the case a tab group gets wrong — a page that reads its query
// param once and never again. What moved away (the scenarios, the validator,
// the reset, the simulated clock) must not be here any more.

import { provideZonelessChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, ParamMap } from '@angular/router';
import { BehaviorSubject } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiService } from '../../core/api.service';
import { ApplicationVersion } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { provideSession } from '../../core/testing/session';
import { DebugPage } from './debug-page';

describe('DebugPage — onglets', () => {
  let fixture: ComponentFixture<DebugPage>;
  let params: BehaviorSubject<ParamMap>;

  /** The versions `GET /api/debug/versions` answers, the latest first. */
  let versions: ApplicationVersion[] = [];

  /** Every `GET` the page makes, answered by its path. */
  function answer(path: string): Promise<unknown> {
    return Promise.resolve(path === '/api/debug/versions' ? versions : { adminEmail: null });
  }

  async function rendre(options: { onglet?: string; admin?: boolean } = {}): Promise<void> {
    params = new BehaviorSubject<ParamMap>(
      convertToParamMap(options.onglet ? { onglet: options.onglet } : {}),
    );
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideSession(options.admin ?? true),
        {
          provide: ApiService,
          useValue: {
            get: vi.fn(answer),
            post: vi.fn(),
          },
        },
        { provide: NotificationService, useValue: { notify: vi.fn() } },
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { queryParamMap: params.value }, queryParamMap: params },
        },
      ],
    });
    fixture = TestBed.createComponent(DebugPage);
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function racine(): HTMLElement {
    return fixture.nativeElement as HTMLElement;
  }

  function textOf(): string {
    return racine().textContent!.replace(/\s+/g, ' ');
  }

  /** The tab buttons, by the label a reader sees — the icon's ligature text apart. */
  function onglets(): string[] {
    return Array.from(racine().querySelectorAll('mat-button-toggle')).map((each) =>
      Array.from(each.querySelectorAll('mat-icon'))
        .reduce((libelle, icone) => libelle.replace(icone.textContent!, ''), each.textContent!)
        .trim(),
    );
  }

  async function cliquerOnglet(nom: string): Promise<void> {
    const onglet = Array.from(racine().querySelectorAll('mat-button-toggle')).find((each) =>
      each.textContent!.includes(nom),
    );
    expect(onglet, `onglet « ${nom} » absent`).toBeDefined();
    (onglet as HTMLElement).querySelector('button')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  beforeEach(async () => {
    versions = [];
    await rendre();
  });

  it('tells anybody but an administrator why, and asks the server nothing', async () => {
    await rendre({ admin: false });
    expect(onglets()).toEqual([]);
    expect(textOf()).toContain('réservée aux administrateurs');
    const get = TestBed.inject(ApiService).get as ReturnType<typeof vi.fn>;
    expect(get).not.toHaveBeenCalled();
  });

  it('names its two tabs and opens on the raw analysis', () => {
    expect(onglets()).toEqual(['Résolution', 'Vérifications']);
    expect(textOf()).toContain('Dernière analyse');
    expect(textOf()).toContain("Documentation de l'API");
    expect(textOf()).not.toContain('Envoyer un mail de test');
  });

  it('keeps the raw checks on the Vérifications tab, pgAdmin included', async () => {
    await cliquerOnglet('Vérifications');
    expect(textOf()).toContain('Envoyer un mail de test');
    expect(textOf()).toContain('Mailpit');
    expect(textOf()).toContain('pgAdmin');
  });

  /** Each has a screen of its own now: Fichiers, Éditions, Paramètres › Instance. */
  it('no longer carries the gestures of an organiser or an operator', async () => {
    for (const nom of ['Résolution', 'Vérifications']) {
      await cliquerOnglet(nom);
      expect(textOf()).not.toContain('Vider');
      expect(textOf()).not.toContain('Scénarios');
      expect(textOf()).not.toContain('Validateur YAML');
      expect(racine().querySelector('input#date-du-jour')).toBeNull();
    }
  });

  /**
   * The router reuses this component when one navigates to `/debug` again with
   * another `onglet` — from the palette. Read once in the constructor, the
   * address changed and the screen did not, until an F5.
   */
  it('follows the address instead of reading it once', async () => {
    params.next(convertToParamMap({ onglet: 'verifications' }));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(textOf()).toContain('Envoyer un mail de test');
  });

  it('opens on the default tab when the address names one it does not know', async () => {
    await rendre({ onglet: 'validateur-yaml' });

    expect(textOf()).toContain('Dernière analyse');
  });

  /** The output panel answers an action of one tab and is read after it. */
  it('keeps the output panel under every tab', async () => {
    expect(racine().querySelector('app-output-panel')).not.toBeNull();

    await cliquerOnglet('Vérifications');
    expect(racine().querySelector('app-output-panel')).not.toBeNull();
  });

  /** What an incident report reads after a rollback: who migrated the database, who opened it next. */
  it('lists the versions that opened the database on the raw analysis tab', async () => {
    versions = [
      { version: '1.2.4', firstStartedAt: '2026-09-02T08:00:00Z', latestMigration: '116' },
      { version: '1.3.0', firstStartedAt: '2026-09-01T08:00:00Z', latestMigration: '116' },
    ];
    await rendre();

    const rows = Array.from(racine().querySelectorAll('.debug-versions tbody tr')).map((row) =>
      row.textContent!.replace(/\s+/g, ' ').trim(),
    );
    expect(rows).toHaveLength(2);
    expect(rows[0]).toContain('1.2.4');
    expect(rows[0]).toContain('V116');
    expect(rows[1]).toContain('1.3.0');
  });

  it('says so when no version has been recorded yet', () => {
    expect(textOf()).toContain("Aucune version n'est encore enregistrée sur cette base.");
  });
});
