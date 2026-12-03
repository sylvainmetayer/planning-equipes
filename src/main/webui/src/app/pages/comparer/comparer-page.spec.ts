// « Comparer deux versions »: the host of the versions view. What only it decides:
// the heading, and that a retired `?vue=editions` address still opens the versions.

import { Component, provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it } from 'vitest';
import { provideSession } from '../../core/testing/session';
import { ComparerPage } from './comparer-page';
import { ComparerVersionsView } from './comparer-versions-view';

@Component({ selector: 'app-comparer-versions-view', template: '<p>versions</p>' })
class FakeVersions {}

describe('ComparerPage', () => {
  it('draws the heading and the versions view', async () => {
    TestBed.configureTestingModule({
      providers: [provideZonelessChangeDetection(), provideRouter([]), provideSession(true)],
    });
    TestBed.overrideComponent(ComparerPage, {
      remove: { imports: [ComparerVersionsView] },
      add: { imports: [FakeVersions] },
    });
    const fixture = TestBed.createComponent(ComparerPage);
    await fixture.whenStable();
    const racine = fixture.nativeElement as HTMLElement;
    expect(racine.querySelector('h1')?.textContent).toContain('Comparer deux versions');
    expect(racine.querySelector('app-comparer-versions-view')).not.toBeNull();
  });
});
