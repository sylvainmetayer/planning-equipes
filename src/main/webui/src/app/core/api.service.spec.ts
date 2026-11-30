import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';
import {
  ApiError,
  ApiService,
  CODE_MODIFICATION_CONCURRENTE,
  attachmentName,
  toError,
} from './api.service';

describe('toError', () => {
  it('uses the server-provided message when the error body carries one', () => {
    const response = new HttpErrorResponse({
      status: 400,
      error: { message: 'Créneau invalide' },
    });
    expect(toError(response).message).toBe('Créneau invalide');
  });

  it('falls back to the status code when the body has no message', () => {
    const response = new HttpErrorResponse({ status: 500, error: 'boom' });
    expect(toError(response).message).toBe('Échec de la requête (code 500)');
  });

  it('falls back to the status code when the body is null', () => {
    const response = new HttpErrorResponse({ status: 409, error: null });
    expect(toError(response).message).toBe('Échec de la requête (code 409)');
  });

  it('says the server is busy for a 429 whose body is a proxy page', () => {
    const response = new HttpErrorResponse({
      status: 429,
      error: '<html>Too Many Requests</html>',
    });
    expect(toError(response).message).toBe(
      'Le serveur est très sollicité : réessayez dans un instant.',
    );
  });

  it('keeps the sentence the application itself puts in a 429', () => {
    const response = new HttpErrorResponse({
      status: 429,
      error: { message: 'Trop de tentatives, patientez 60 s' },
    });
    expect(toError(response).message).toBe('Trop de tentatives, patientez 60 s');
  });

  it('says a server out of reach is not answering, and proposes to try again', () => {
    // Status 0: the browser got no answer at all (network down, server stopped).
    const response = new HttpErrorResponse({ status: 0, error: new ProgressEvent('error') });
    expect(toError(response).message).toBe(
      'Le serveur ne répond pas : vérifiez la connexion, puis réessayez dans un instant.',
    );
  });

  it('returns a non-HTTP Error unchanged', () => {
    const original = new Error('offline');
    expect(toError(original)).toBe(original);
  });

  it('wraps a non-Error value into an Error', () => {
    const result = toError('unexpected');
    expect(result).toBeInstanceOf(Error);
    expect(result.message).toBe('unexpected');
  });
});

describe('toError — le code du corps', () => {
  it('garde le code MODIFICATION_CONCURRENTE que porte le 409 d’une écriture périmée', () => {
    const response = new HttpErrorResponse({
      status: 409,
      error: {
        message: 'Modifiée par une autre session',
        code: 'MODIFICATION_CONCURRENTE',
        modifieLe: '2026-09-06T10:00:00Z',
      },
    });
    const error = toError(response) as ApiError;
    expect(error).toBeInstanceOf(ApiError);
    expect(error.code).toBe(CODE_MODIFICATION_CONCURRENTE);
    expect(error.modificationConcurrente).toBe(true);
  });

  it('ne prend pas un 409 sans code pour une modification concurrente', () => {
    const response = new HttpErrorResponse({ status: 409, error: { message: 'Solveur occupé' } });
    const error = toError(response) as ApiError;
    expect(error.code).toBeNull();
    expect(error.modificationConcurrente).toBe(false);
  });
});

describe('attachmentName', () => {
  it('reads the name the server gave the file, and nothing when it gave none', () => {
    expect(attachmentName('attachment; filename="archive-annee-2026-2026-09-25.zip"')).toBe(
      'archive-annee-2026-2026-09-25.zip',
    );
    expect(attachmentName('attachment')).toBeNull();
    expect(attachmentName(null)).toBeNull();
  });
});

describe('a refused download', () => {
  it('shows the sentence the server wrote, read out of the Blob it arrived as', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    const api = TestBed.inject(ApiService);
    const http = TestBed.inject(HttpTestingController);
    const download = api.downloadGet('/api/export', 'x.zip', 'application/zip');
    http.expectOne('/api/export').flush(
      new Blob([JSON.stringify({ message: 'Aucun plan publié', code: 'X' })], {
        type: 'application/json',
      }),
      { status: 409, statusText: 'Conflict' },
    );
    const error = await download.catch((caught: unknown) => caught);
    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).message).toBe('Aucun plan publié');
    expect((error as ApiError).kind).toBe('conflict');
  });

  it('words the status when the Blob holds no JSON', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    const api = TestBed.inject(ApiService);
    const http = TestBed.inject(HttpTestingController);
    const download = api.downloadPost('/api/export', 'x.pdf', {}, 'application/pdf');
    http
      .expectOne('/api/export')
      .flush(new Blob(['<html>Bad gateway</html>']), { status: 502, statusText: 'Bad Gateway' });
    const error = await download.catch((caught: unknown) => caught);
    expect((error as Error).message).toBe(
      'Le serveur ne répond pas : vérifiez la connexion, puis réessayez dans un instant.',
    );
  });
});

describe('the gesture read', () => {
  it('carries the header that lets the server renew the session, and an ordinary read does not', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    const api = TestBed.inject(ApiService);
    const http = TestBed.inject(HttpTestingController);

    const keepAlive = api.getAsGesture('/api/auth/me');
    const first = http.expectOne('/api/auth/me');
    expect(first.request.headers.get('X-User-Gesture')).toBe('1');
    first.flush({});
    await keepAlive;
    const poll = api.get('/api/machine-calcul');
    const request = http.expectOne('/api/machine-calcul');
    expect(request.request.headers.has('X-User-Gesture')).toBe(false);
    request.flush({});
    await poll;
  });
});
