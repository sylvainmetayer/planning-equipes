// A server that refuses or does not answer: every settings card says so, once
// per gesture, instead of staying silent on a list that never came.

import { provideZonelessChangeDetection, Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { describe, expect, it, vi } from 'vitest';
import { AdminApi } from '../../core/api/admin-api';
import { AffichageMuralApi } from '../../core/api/affichage-mural-api';
import { ApiKeysApi } from '../../core/api/api-keys-api';
import { ComptesApi } from '../../core/api/comptes-api';
import { ConsignesApi } from '../../core/api/consignes-api';
import { McpApi } from '../../core/api/mcp-api';
import { WeatherApi } from '../../core/api/weather-api';
import { WebhooksApi } from '../../core/api/webhooks-api';
import { NotificationService } from '../../core/notification.service';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { ConfirmService } from '../../shared/confirm-dialog';
import { AujourdhuiTv } from '../jour-j/aujourdhui-tv';
import { AffichageMuralLinks } from './affichage-mural-links';
import { ApiKeysCard } from './api-keys-card';
import { ParametresMeteoPanel } from './parametres-meteo';
import { ResponsablesBatch } from './responsables-batch';
import { WebhookLivraisonsDialog } from './webhook-livraisons-dialog';
import { WebhooksCard } from './webhooks-card';

/** An API none of whose calls succeeds, whichever is made. */
const down = new Proxy(
  {},
  {
    get: (_target, name) =>
      // Angular asks the provider for this one when the test ends.
      name === 'ngOnDestroy' ? undefined : () => Promise.reject(new Error('Serveur injoignable')),
  },
);

const ROW = { id: 'x', name: 'slack', libelle: 'TV' };

// A card's gestures are protected: the template calls them, and so does this table.
type Gesture = (card: any) => unknown;

const GESTURES: [string, Type<unknown>, Gesture][] = [
  ['wall links, read', AffichageMuralLinks, (card) => card.load()],
  [
    'wall links, created',
    AffichageMuralLinks,
    (card) => {
      card.libelle = 'Hall';
      return card.create();
    },
  ],
  ['wall links, revoked', AffichageMuralLinks, (card) => card.revoquer(ROW)],
  ['API keys, read', ApiKeysCard, (card) => card.load()],
  ['API keys, renewed', ApiKeysCard, (card) => card.renew(ROW)],
  [
    'weather, saved',
    ParametresMeteoPanel,
    (card) => {
      card.reglages.set({});
      return card.save();
    },
  ],
  ['weather, tried', ParametresMeteoPanel, (card) => card.tester()],
  ['managers, invited', ResponsablesBatch, (card) => card.apply()],
  ['webhook deliveries, read', WebhookLivraisonsDialog, (card) => card.reload()],
  ['webhook delivery, sent again', WebhookLivraisonsDialog, (card) => card.resend(ROW)],
  ['webhooks, read', WebhooksCard, (card) => card.load()],
  ['webhook, tried', WebhooksCard, (card) => card.test(ROW)],
  ['webhook secret, renewed', WebhooksCard, (card) => card.regenerate(ROW)],
  ['webhook, deleted', WebhooksCard, (card) => card.remove(ROW)],
  ['television of the day, opened', AujourdhuiTv, (card) => card.open()],
  ['television of the day, link created', AujourdhuiTv, (card) => card.create()],
];

describe('a failed gesture is told', () => {
  it.each(GESTURES)('%s', async (_name, component, gesture) => {
    const notify = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        ...[
          AdminApi,
          AffichageMuralApi,
          ApiKeysApi,
          ComptesApi,
          ConsignesApi,
          McpApi,
          WeatherApi,
          WebhooksApi,
        ].map((api) => ({ provide: api, useValue: down })),
        { provide: NotificationService, useValue: { notify } },
        { provide: ConfirmService, useValue: { ask: () => Promise.resolve(true) } },
        { provide: ReferenceDataStore, useValue: { emplacements: () => [] } },
        { provide: MatDialog, useValue: {} },
        { provide: MatDialogRef, useValue: {} },
        { provide: MAT_DIALOG_DATA, useValue: { webhook: ROW } },
      ],
    });
    // Never rendered: only the gesture runs, not the reading on arrival.
    await gesture(TestBed.createComponent(component).componentInstance);
    expect(notify.mock.calls).toEqual([
      [{ title: 'Erreur', message: 'Serveur injoignable', variant: 'error' }],
    ]);
  });
});
