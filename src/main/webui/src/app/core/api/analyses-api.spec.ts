import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiService } from '../api.service';
import { AnalysesApi } from './analyses-api';

describe('AnalysesApi', () => {
  const get = vi.fn();
  let api: AnalysesApi;

  beforeEach(() => {
    get.mockReset();
    TestBed.configureTestingModule({
      providers: [provideZonelessChangeDetection(), { provide: ApiService, useValue: { get } }],
    });
    api = TestBed.inject(AnalysesApi);
  });

  it('asks the fiches changed over a period, leaving an open bound out of the address', async () => {
    get.mockResolvedValue({ fiches: [] });

    await api.changedFiches('2026-08-01T10:00:00Z', '');

    expect(get).toHaveBeenCalledExactlyOnceWith(
      '/api/historique/fiches?depuis=2026-08-01T10%3A00%3A00Z',
    );
  });
});
