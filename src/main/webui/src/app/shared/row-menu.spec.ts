import { Component, provideZonelessChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';
import { SessionStore } from '../core/session.store';
import { RowMenu } from './row-menu';

@Component({
  imports: [RowMenu],
  template: `<app-row-menu name="Stand A" [consultable]="consultable()" />`,
})
class Host {
  readonly consultable = signal(false);
}

async function render(lectureSeule: boolean, consultable: boolean): Promise<HTMLElement> {
  TestBed.configureTestingModule({
    providers: [
      provideZonelessChangeDetection(),
      { provide: SessionStore, useValue: { lectureSeule: signal(lectureSeule) } },
    ],
  });
  const fixture = TestBed.createComponent(Host);
  fixture.componentInstance.consultable.set(consultable);
  await fixture.whenStable();
  return fixture.nativeElement as HTMLElement;
}

describe('RowMenu', () => {
  it('marks « Modifier » as a write, hidden from a lecteur by the global rule', async () => {
    const el = await render(false, false);
    expect(el.querySelector('.row-edit')?.classList).toContain('write-action');
    expect(el.querySelector('.row-menu-trigger')).not.toBeNull();
  });

  it('drops the « ⋯ » of a lecteur when the page projects nothing it keeps', async () => {
    expect((await render(true, false)).querySelector('.row-menu-trigger')).toBeNull();
  });

  it('keeps the « ⋯ » of a lecteur when the page projects a read', async () => {
    expect((await render(true, true)).querySelector('.row-menu-trigger')).not.toBeNull();
  });
});
