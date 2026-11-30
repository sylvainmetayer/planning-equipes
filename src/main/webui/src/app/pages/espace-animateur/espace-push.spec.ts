import { describe, expect, it } from 'vitest';
import { PushEnvironment, keyBytes, pushSupport, subscriptionRequest } from './espace-push';

const capable: PushEnvironment = {
  hasServiceWorker: true,
  hasPushManager: true,
  hasNotification: true,
  userAgent: 'Mozilla/5.0 (Linux; Android 14) Chrome/130',
  maxTouchPoints: 5,
  standalone: false,
};
const iphoneInATab: PushEnvironment = {
  ...capable,
  hasPushManager: false,
  userAgent: 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) Safari/604.1',
};

describe('pushSupport', () => {
  it('is ready where service workers, push and notifications all exist', () => {
    expect(pushSupport(capable)).toBe('ready');
  });

  it('asks an iPhone tab to install the espace first, and an installed one is judged by its own APIs', () => {
    expect(pushSupport(iphoneInATab)).toBe('install-first');
    expect(pushSupport({ ...iphoneInATab, standalone: true })).toBe('unsupported');
    expect(pushSupport({ ...iphoneInATab, standalone: true, hasPushManager: true })).toBe('ready');
  });

  it('reads an iPad that introduces itself as a Mac', () => {
    const ipad = {
      ...iphoneInATab,
      userAgent: 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) Safari/605.1.15',
      maxTouchPoints: 5,
    };
    expect(pushSupport(ipad)).toBe('install-first');
    expect(pushSupport({ ...ipad, maxTouchPoints: 0 })).toBe('unsupported');
  });

  it('is unsupported elsewhere: the mail stays the way to be told', () => {
    expect(pushSupport({ ...capable, hasServiceWorker: false })).toBe('unsupported');
    expect(pushSupport({ ...capable, hasNotification: false })).toBe('unsupported');
  });
});

describe('keyBytes', () => {
  it('decodes the unpadded base64url the server publishes', () => {
    // 0x04 0xfb 0xff, and the characters that differ from base64.
    expect(Array.from(keyBytes('BPv_'))).toEqual([4, 251, 255]);
    expect(Array.from(keyBytes('AQI'))).toEqual([1, 2]);
  });
});

describe('subscriptionRequest', () => {
  it('keeps the three fields the server wants', () => {
    expect(
      subscriptionRequest({ endpoint: 'https://push.example/x', keys: { p256dh: 'P', auth: 'A' } }),
    ).toEqual({ endpoint: 'https://push.example/x', p256dh: 'P', auth: 'A' });
  });

  it('is null when a key is missing, so nothing half-formed is sent', () => {
    expect(
      subscriptionRequest({ endpoint: 'https://push.example/x', keys: { auth: 'A' } }),
    ).toBeNull();
    expect(subscriptionRequest({ keys: { p256dh: 'P', auth: 'A' } })).toBeNull();
  });
});
