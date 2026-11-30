// « Mon compte » outside the administration: the page of /compte under a toolbar of its own.

import { Location } from '@angular/common';
import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';
import { AdminApi } from '../../core/api/admin-api';
import { TotpApi } from '../../core/api/totp-api';
import { ConfirmService } from '../../shared/confirm-dialog';
import { fakeOf, provideFake } from '../../core/testing/fake';
import { CompteSeul } from './compte-seul';

describe('CompteSeul', () => {
  it('shows the second factor page, reads only its own route, and goes back where it came from', async () => {
    const totp = fakeOf<TotpApi>({
      status: () =>
        Promise.resolve({
          eligible: true,
          actif: false,
          codesSecoursRestants: 0,
          disponible: true,
        }),
    });
    const back = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        provideFake(TotpApi, totp),
        provideFake(AdminApi, fakeOf<AdminApi>({ logout: vi.fn() })),
        { provide: ConfirmService, useValue: { ask: vi.fn() } },
        { provide: Location, useValue: { back } },
      ],
    });

    const fixture = TestBed.createComponent(CompteSeul);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;
    expect(totp.status).toHaveBeenCalledOnce();
    expect(element.querySelector('app-compte-page')).not.toBeNull();
    expect(element.textContent).toContain('Second facteur par application');
    element.querySelector<HTMLButtonElement>('mat-toolbar button')?.click();
    expect(back).toHaveBeenCalledOnce();
  });
});
