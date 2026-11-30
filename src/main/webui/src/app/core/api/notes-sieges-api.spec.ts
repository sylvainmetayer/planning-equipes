import { TestBed } from '@angular/core/testing';
import { provideZonelessChangeDetection } from '@angular/core';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiService } from '../api.service';
import { NotesSiegesApi } from './notes-sieges-api';

class FakeApi {
  get = vi.fn((_url: string) => Promise.resolve([]));
  put = vi.fn((_url: string, _body: unknown) => Promise.resolve({}));
  delete = vi.fn((_url: string) => Promise.resolve());
}

describe('NotesSiegesApi', () => {
  let service: NotesSiegesApi;
  let api: FakeApi;
  const key = { standId: 'S 1', jour: '2026-07-11', heureDebut: '14:00', heureFin: '16:00' };

  beforeEach(() => {
    api = new FakeApi();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        NotesSiegesApi,
        { provide: ApiService, useValue: api },
      ],
    });
    service = TestBed.inject(NotesSiegesApi);
  });

  it('keys a note by the natural key of its seat group, encoded', async () => {
    await service.save(key, 'Julie a la clé', null);
    await service.remove(key);

    expect(api.put).toHaveBeenCalledWith('/api/notes-sieges/S%201/2026-07-11/14%3A00/16%3A00', {
      texte: 'Julie a la clé',
      modifieLe: null,
    });
    expect(api.delete).toHaveBeenCalledWith('/api/notes-sieges/S%201/2026-07-11/14%3A00/16%3A00');
  });

  it('reads the notes of one day', async () => {
    await service.ofDay('2026-07-11');
    expect(api.get).toHaveBeenCalledWith('/api/notes-sieges?jour=2026-07-11');
  });
});
