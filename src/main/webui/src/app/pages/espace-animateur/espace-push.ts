// Push notifications of the espace (experimental), the pure side: what this browser
// can do about them, and the two conversions a subscription needs.

import { PushSubscriptionRequest } from '../../core/models';

/**
 * What this browser can do:
 * - `ready`: it can receive pushes;
 * - `install-first`: an iPhone or iPad whose browser tab cannot — Safari only receives
 *   them for an espace added to the home screen and opened from there;
 * - `unsupported`: anything else; the mail stays the way to be told.
 */
export type PushSupport = 'ready' | 'install-first' | 'unsupported';

/** The slice of the browser this decision reads, so it can be tested without one. */
export interface PushEnvironment {
  hasServiceWorker: boolean;
  hasPushManager: boolean;
  hasNotification: boolean;
  userAgent: string;
  maxTouchPoints: number;
  standalone: boolean;
}

/** An iPhone, an iPod or an iPad — which since iPadOS 13 introduces itself as a Mac with a touch screen. */
function isApple(env: PushEnvironment): boolean {
  return (
    /iPhone|iPad|iPod/.test(env.userAgent) ||
    (/Macintosh/.test(env.userAgent) && env.maxTouchPoints > 1)
  );
}

export function pushSupport(env: PushEnvironment): PushSupport {
  if (env.hasServiceWorker && env.hasPushManager && env.hasNotification) {
    return 'ready';
  }
  return isApple(env) && !env.standalone ? 'install-first' : 'unsupported';
}

/** The environment of this browser; `undefined` outside one (server, test without a DOM). */
export function currentPushEnvironment(): PushEnvironment {
  return {
    hasServiceWorker: typeof navigator !== 'undefined' && 'serviceWorker' in navigator,
    hasPushManager: typeof window !== 'undefined' && 'PushManager' in window,
    hasNotification: typeof window !== 'undefined' && 'Notification' in window,
    userAgent: typeof navigator === 'undefined' ? '' : navigator.userAgent,
    maxTouchPoints: typeof navigator === 'undefined' ? 0 : navigator.maxTouchPoints,
    standalone:
      typeof window !== 'undefined' &&
      (window.matchMedia?.('(display-mode: standalone)').matches === true ||
        (navigator as Navigator & { standalone?: boolean }).standalone === true),
  };
}

/** `applicationServerKey` wants the bytes of the base64url key the server published. */
export function keyBytes(base64Url: string): Uint8Array<ArrayBuffer> {
  const padded = base64Url
    .replace(/-/g, '+')
    .replace(/_/g, '/')
    .padEnd(Math.ceil(base64Url.length / 4) * 4, '=');
  const raw = atob(padded);
  const bytes = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i += 1) {
    bytes[i] = raw.charCodeAt(i);
  }
  return bytes;
}

/** What `PushSubscription.toJSON()` holds, as the server's request; `null` when a key is missing. */
export function subscriptionRequest(
  subscription: PushSubscriptionJSON,
): PushSubscriptionRequest | null {
  const { endpoint, keys } = subscription;
  return endpoint && keys?.['p256dh'] && keys['auth']
    ? { endpoint, p256dh: keys['p256dh'], auth: keys['auth'] }
    : null;
}
