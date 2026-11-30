// Push notifications of the espace (experimental): the server's state for this person, whether
// THIS device holds a subscription, and the two gestures — activate, withdraw. Nothing is
// registered, and no service worker is, until the person asks.

import { Injectable, computed, inject, signal } from '@angular/core';
import { toError } from './api.service';
import { EspacePushApi } from './api/espace-push-api';
import { PushStateView } from './models';
import {
  PushSupport,
  currentPushEnvironment,
  keyBytes,
  pushSupport,
  subscriptionRequest,
} from '../pages/espace-animateur/espace-push';

/** The one worker of the application: it shows a notification and opens the espace, nothing more. */
const WORKER = '/sw.js';
/** Its scope is the espace alone. */
const SCOPE = '/animateur/';

@Injectable({ providedIn: 'root' })
export class EspacePushService {
  private readonly api = inject(EspacePushApi);

  private readonly _state = signal<PushStateView | null>(null);
  /** What the server says for this person; `null` until read, and when it could not be. */
  readonly state = this._state.asReadonly();

  private readonly _enabledHere = signal(false);
  /** This browser holds a subscription the server knows. */
  readonly enabledHere = this._enabledHere.asReadonly();

  private readonly _busy = signal(false);
  readonly busy = this._busy.asReadonly();

  private readonly _error = signal<string | null>(null);
  readonly error = this._error.asReadonly();

  private readonly _denied = signal(false);
  /** The person refused the browser's permission (or blocked it earlier): it cannot be asked again from here. */
  readonly denied = this._denied.asReadonly();

  /** What this browser can do — decided once, from what it exposes. */
  readonly support = computed<PushSupport>(() => pushSupport(currentPushEnvironment()));

  /** Reads the server's state, and whether this device is already subscribed. */
  async load(jeton: string): Promise<void> {
    this._error.set(null);
    try {
      this._state.set(await this.api.state(jeton));
    } catch {
      // A missing control is better than a broken page: the espace works without it.
      this._state.set(null);
      return;
    }
    if (this.support() === 'ready') {
      this._denied.set(Notification.permission === 'denied');
      this._enabledHere.set((await this.currentSubscription()) !== null);
    }
  }

  /** The explicit act: ask the permission, subscribe this browser, tell the server. */
  async enable(jeton: string): Promise<void> {
    const state = this._state();
    if (!state?.available || this.support() !== 'ready') {
      return;
    }
    this._busy.set(true);
    this._error.set(null);
    try {
      const permission = await Notification.requestPermission();
      this._denied.set(permission === 'denied');
      if (permission !== 'granted') {
        return;
      }
      const registration = await navigator.serviceWorker.register(WORKER, { scope: SCOPE });
      await navigator.serviceWorker.ready;
      const subscription =
        (await registration.pushManager.getSubscription()) ??
        (await registration.pushManager.subscribe({
          userVisibleOnly: true,
          applicationServerKey: keyBytes(state.publicKey),
        }));
      const request = subscriptionRequest(subscription.toJSON());
      if (!request) {
        throw new Error(
          $localize`:@@espace.notifications.erreurCles:Ce navigateur n'a pas donné ses clés d'abonnement.`,
        );
      }
      this._state.set(await this.api.subscribe(jeton, request));
      this._enabledHere.set(true);
    } catch (error) {
      this._error.set(toError(error).message);
    } finally {
      this._busy.set(false);
    }
  }

  /** One gesture: the server forgets this device, and so does the browser. */
  async disable(jeton: string): Promise<void> {
    this._busy.set(true);
    this._error.set(null);
    try {
      const subscription = await this.currentSubscription();
      if (subscription) {
        this._state.set(await this.api.unsubscribe(jeton, { endpoint: subscription.endpoint }));
        await subscription.unsubscribe();
      }
      this._enabledHere.set(false);
    } catch (error) {
      this._error.set(toError(error).message);
    } finally {
      this._busy.set(false);
    }
  }

  private async currentSubscription(): Promise<PushSubscription | null> {
    const registration = await navigator.serviceWorker.getRegistration(SCOPE);
    return (await registration?.pushManager.getSubscription()) ?? null;
  }
}
