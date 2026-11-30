// The push control of the espace: absent where the instance does not offer it, honest about
// what this browser can do, and an explicit act — nothing is requested until the button is pressed.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it, vi } from 'vitest';
import { EspaceAnimateurService } from '../../core/espace-animateur.service';
import { EspacePushService } from '../../core/espace-push.service';
import { PushStateView } from '../../core/models';
import { PushSupport } from './espace-push';
import { EspaceNotifications } from './espace-notifications';

interface Setup {
  state: PushStateView | null;
  support?: PushSupport;
  enabledHere?: boolean;
  denied?: boolean;
  error?: string | null;
}

async function render(setup: Setup) {
  const push = {
    state: signal(setup.state),
    support: signal<PushSupport>(setup.support ?? 'ready'),
    enabledHere: signal(setup.enabledHere ?? false),
    denied: signal(setup.denied ?? false),
    busy: signal(false),
    error: signal(setup.error ?? null),
    load: vi.fn().mockResolvedValue(undefined),
    enable: vi.fn().mockResolvedValue(undefined),
    disable: vi.fn().mockResolvedValue(undefined),
  };
  TestBed.configureTestingModule({
    providers: [
      provideZonelessChangeDetection(),
      { provide: EspacePushService, useValue: push },
      { provide: EspaceAnimateurService, useValue: { jeton: signal('jeton-1') } },
    ],
  });
  const fixture = TestBed.createComponent(EspaceNotifications);
  await fixture.whenStable();
  return { root: fixture.nativeElement as HTMLElement, push, fixture };
}

const offered: PushStateView = { available: true, publicKey: 'BKEY', devices: 0, maxDevices: 5 };

describe('EspaceNotifications', () => {
  it('draws nothing where the instance does not offer push: no dead button', async () => {
    const { root } = await render({ state: { ...offered, available: false, publicKey: '' } });
    expect(root.querySelector('mat-card')).toBeNull();
    expect(root.querySelector('button')).toBeNull();
  });

  it('draws nothing while the state is unknown', async () => {
    const { root } = await render({ state: null });
    expect(root.querySelector('mat-card')).toBeNull();
  });

  it('reads the state of the espace once, from its token', async () => {
    const { push } = await render({ state: offered });
    expect(push.load).toHaveBeenCalledWith('jeton-1');
  });

  it('carries the word « expérimental »', async () => {
    const { root } = await render({ state: offered });
    expect(root.querySelector('h2')!.textContent).toContain('expérimental');
  });

  it('asks nothing until the person presses the button, then activates', async () => {
    const { root, push, fixture } = await render({ state: offered });
    expect(push.enable).not.toHaveBeenCalled();

    const button = root.querySelector('button')!;
    expect(button.textContent).toContain('Activer les notifications');
    button.click();
    await fixture.whenStable();

    expect(push.enable).toHaveBeenCalledWith('jeton-1');
  });

  it('withdraws in one gesture once activated on this device', async () => {
    const { root, push, fixture } = await render({ state: offered, enabledHere: true });
    expect(root.textContent).toContain('Activées sur cet appareil');

    root.querySelector('button')!.click();
    await fixture.whenStable();

    expect(push.disable).toHaveBeenCalledWith('jeton-1');
  });

  it('tells an iPhone tab to add the espace to the home screen, with no button', async () => {
    const { root } = await render({ state: offered, support: 'install-first' });
    expect(root.textContent).toContain("l'écran d'accueil");
    expect(root.textContent).toContain('Non garanti sur iPhone');
    expect(root.querySelector('button')).toBeNull();
  });

  it('says a browser without push cannot, and that the mail stays', async () => {
    const { root } = await render({ state: offered, support: 'unsupported' });
    expect(root.textContent).toContain('par e-mail');
    expect(root.querySelector('button')).toBeNull();
  });

  it('says where to unblock a refused permission instead of a button that cannot work', async () => {
    const { root } = await render({ state: offered, denied: true });
    expect(root.textContent).toContain('bloquées');
    expect(root.querySelector('button')).toBeNull();
  });

  it('announces a failure', async () => {
    const { root } = await render({ state: offered, error: 'Boum' });
    expect(root.querySelector('[role="alert"]')!.textContent).toContain('Boum');
  });
});
