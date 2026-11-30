// The gestures of the push notifications: the permission is asked on the button and nowhere
// else, the worker is registered then and not before, and a refusal leaves nothing behind.

import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { EspacePushApi } from './api/espace-push-api';
import { EspacePushService } from './espace-push.service';
import { PushStateView } from './models';

const offered: PushStateView = { available: true, publicKey: 'BPv_', devices: 0, maxDevices: 5 };

describe('EspacePushService', () => {
  const subscribeOnBrowser = vi.fn();
  const unsubscribeOnBrowser = vi.fn().mockResolvedValue(true);
  let current: unknown;
  const register = vi.fn();
  const getRegistration = vi.fn();
  const api = {
    state: vi.fn(),
    subscribe: vi.fn(),
    unsubscribe: vi.fn(),
  };

  const subscription = {
    endpoint: 'https://push.example/abc',
    toJSON: () => ({ endpoint: 'https://push.example/abc', keys: { p256dh: 'P', auth: 'A' } }),
    unsubscribe: unsubscribeOnBrowser,
  };

  function browser(permission: NotificationPermission): void {
    const pushManager = {
      getSubscription: vi.fn(async () => current ?? null),
      subscribe: subscribeOnBrowser.mockImplementation(async () => (current = subscription)),
    };
    const registration = { pushManager };
    register.mockResolvedValue(registration);
    getRegistration.mockResolvedValue(registration);
    vi.stubGlobal(
      'Notification',
      Object.assign(vi.fn(), {
        permission,
        requestPermission: vi.fn().mockResolvedValue(permission),
      }),
    );
    Object.defineProperty(window, 'PushManager', { value: class {}, configurable: true });
    Object.defineProperty(navigator, 'serviceWorker', {
      value: { register, getRegistration, ready: Promise.resolve(registration) },
      configurable: true,
    });
  }

  function service(): EspacePushService {
    TestBed.configureTestingModule({
      providers: [provideZonelessChangeDetection(), { provide: EspacePushApi, useValue: api }],
    });
    return TestBed.inject(EspacePushService);
  }

  beforeEach(() => {
    current = null;
    vi.clearAllMocks();
    api.state.mockResolvedValue(offered);
    api.subscribe.mockResolvedValue({ ...offered, devices: 1 });
    api.unsubscribe.mockResolvedValue(offered);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    Reflect.deleteProperty(window, 'PushManager');
    Reflect.deleteProperty(navigator, 'serviceWorker');
  });

  it('registers no worker and asks no permission while only reading the state', async () => {
    browser('default');
    const push = service();

    await push.load('jeton-1');

    expect(push.state()).toEqual(offered);
    expect(register).not.toHaveBeenCalled();
    expect(Notification.requestPermission).not.toHaveBeenCalled();
    expect(push.enabledHere()).toBe(false);
  });

  it('activates: permission, then the worker of the espace scope, then the key, then the server', async () => {
    browser('granted');
    const push = service();
    await push.load('jeton-1');

    await push.enable('jeton-1');

    expect(register).toHaveBeenCalledWith('/sw.js', { scope: '/animateur/' });
    const options = subscribeOnBrowser.mock.calls[0][0];
    expect(options.userVisibleOnly).toBe(true);
    expect(Array.from(options.applicationServerKey as Uint8Array)).toEqual([4, 251, 255]);
    expect(api.subscribe).toHaveBeenCalledWith('jeton-1', {
      endpoint: 'https://push.example/abc',
      p256dh: 'P',
      auth: 'A',
    });
    expect(push.enabledHere()).toBe(true);
    expect(push.state()?.devices).toBe(1);
  });

  it('leaves everything alone when the permission is refused, and says it cannot be asked again', async () => {
    browser('denied');
    const push = service();
    await push.load('jeton-1');

    await push.enable('jeton-1');

    expect(register).not.toHaveBeenCalled();
    expect(api.subscribe).not.toHaveBeenCalled();
    expect(push.denied()).toBe(true);
    expect(push.enabledHere()).toBe(false);
  });

  it('withdraws in one gesture: the server forgets the device, then the browser does', async () => {
    browser('granted');
    const push = service();
    await push.load('jeton-1');
    await push.enable('jeton-1');

    await push.disable('jeton-1');

    expect(api.unsubscribe).toHaveBeenCalledWith('jeton-1', {
      endpoint: 'https://push.example/abc',
    });
    expect(unsubscribeOnBrowser).toHaveBeenCalled();
    expect(push.enabledHere()).toBe(false);
  });

  it('says so when the server refuses, and keeps the device unactivated', async () => {
    browser('granted');
    api.subscribe.mockRejectedValue(new Error('Vous avez déjà 5 appareils'));
    const push = service();
    await push.load('jeton-1');

    await push.enable('jeton-1');

    expect(push.error()).toContain('5 appareils');
    expect(push.enabledHere()).toBe(false);
  });

  it('does nothing where the instance offers no push', async () => {
    browser('granted');
    api.state.mockResolvedValue({ ...offered, available: false, publicKey: '' });
    const push = service();
    await push.load('jeton-1');

    await push.enable('jeton-1');

    expect(register).not.toHaveBeenCalled();
  });

  it('shows no control when the state cannot be read: the espace works without it', async () => {
    browser('granted');
    api.state.mockRejectedValue(new Error('boom'));
    const push = service();

    await push.load('jeton-1');

    expect(push.state()).toBeNull();
  });
});
