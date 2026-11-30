// The push notifications of the espace (experimental), under the person's own address and session.

import { Injectable, inject } from '@angular/core';
import { ApiService } from '../api.service';
import { PushDeviceRequest, PushStateView, PushSubscriptionRequest } from '../models';

@Injectable({ providedIn: 'root' })
export class EspacePushApi {
  private readonly api = inject(ApiService);

  /** Whether push is offered here, the key a browser subscribes against, and this person's devices. */
  state(jeton: string): Promise<PushStateView> {
    return this.api.get<PushStateView>(`/api/espace-animateur/${jeton}/notifications-push`);
  }

  /** Registers this device — or registers it again. */
  subscribe(jeton: string, subscription: PushSubscriptionRequest): Promise<PushStateView> {
    return this.api.put<PushStateView>(
      `/api/espace-animateur/${jeton}/notifications-push`,
      subscription,
    );
  }

  /** Withdraws this device; its address travels in the body, never in the path. */
  unsubscribe(jeton: string, device: PushDeviceRequest): Promise<PushStateView> {
    return this.api.post<PushStateView>(
      `/api/espace-animateur/${jeton}/notifications-push/retrait`,
      device,
    );
  }
}
