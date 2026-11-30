import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiService } from '../api.service';
import { PlanningEvenement } from '../models';
import { PlanningApi } from './planning-api';

/**
 * The one place the `/api/planning/*` paths are written, so the one place
 * they are asserted: the pages' specs check what they asked for, this one
 * checks where it went.
 */
describe('PlanningApi', () => {
  const api = { get: vi.fn(), post: vi.fn(), downloadGet: vi.fn(), downloadPost: vi.fn() };
  const PLANNING: PlanningEvenement = { animateurs: [], postes: [], score: null };
  let planning: PlanningApi;

  beforeEach(() => {
    for (const stub of Object.values(api)) {
      stub.mockReset();
    }
    TestBed.configureTestingModule({
      providers: [PlanningApi, { provide: ApiService, useValue: api }],
    });
    planning = TestBed.inject(PlanningApi);
  });

  it('reads the persisted plan, the scenario names and the publication preview at their paths', async () => {
    await planning.persistedCount();
    await planning.scenarioNames();
    await planning.publicationPreview();
    await planning.publicationPreview(true);
    await planning.comparableSnapshots();

    expect(api.get.mock.calls.map(([url]) => url)).toEqual([
      '/api/planning/persisted/count',
      '/api/planning/scenarios',
      '/api/planning/publication',
      '/api/planning/publication?dernierRegard=true',
      '/api/planning/versions/comparables',
    ]);
  });

  it('sends both sides of a comparison as query parameters', async () => {
    await planning.compareSnapshots('courant', '8');

    expect(api.get).toHaveBeenCalledWith('/api/planning/versions/compare?base=courant&variante=8');
  });

  it('posts an empty body to publish and to reset', async () => {
    await planning.publish();
    await planning.reset();

    expect(api.post).toHaveBeenNthCalledWith(1, '/api/planning/publication', {});
    expect(api.post).toHaveBeenNthCalledWith(2, '/api/planning/reset', {});
  });

  /** The server reads the plan: the browser names which one, and sends nothing else. */
  it('reads the hours report and its CSV by source, and lets the server choose without one', async () => {
    await planning.hoursReport();
    await planning.hoursReport('publie');
    await planning.exportHours('persiste');

    expect(api.post).not.toHaveBeenCalled();
    expect(api.get.mock.calls.map(([url]) => url)).toEqual([
      '/api/planning/hours?',
      '/api/planning/hours?source=publie',
    ]);
    expect(api.downloadGet).toHaveBeenCalledWith(
      '/api/planning/hours/export?source=persiste',
      'heures-planning.csv',
      'text/csv',
    );
  });

  /** Aiming at a few people is what the body carries, and the only thing (issue #503). */
  it('names the targeted people in the publication body', async () => {
    await planning.publishTo(['a1', 'a2']);

    expect(api.post).toHaveBeenCalledWith('/api/planning/publication', {
      cibles: ['a1', 'a2'],
    });
  });

  it('names the file and the content type of every download', async () => {
    await planning.exportScenario();
    await planning.exportGlobalPdf();
    await planning.exportBundle();

    expect(api.downloadGet).toHaveBeenNthCalledWith(
      1,
      '/api/planning/export-scenario',
      'scenario.yaml',
      'application/x-yaml',
    );
    expect(api.downloadGet).toHaveBeenNthCalledWith(
      2,
      '/api/planning/export/pdf/global',
      'planning-global.pdf',
      'application/pdf',
    );
    expect(api.downloadGet).toHaveBeenNthCalledWith(
      3,
      '/api/planning/export/bundle/all',
      'planning.zip',
      'application/zip',
    );
  });

  // The double-sided sheet is the same archive route, asked for by its format: the
  // organisation prints one page per person instead of five.
  it('asks the double-sided-sheet layout by its format parameter', async () => {
    await planning.exportFeuilles();

    expect(api.downloadGet).toHaveBeenCalledWith(
      '/api/planning/export/pdf/all?feuille=true',
      'planning-feuilles.zip',
      'application/zip',
    );
  });

  // An animateur id is free text: it travels encoded, or a slash in it would change the route.
  it('encodes the animateur id in the per-animateur export and send', async () => {
    await planning.exportForAnimateur('pdf', 'a/1', 'planning.pdf', PLANNING, 'application/pdf');
    await planning.sendToAnimateur('a/1');

    expect(api.downloadPost).toHaveBeenCalledWith(
      '/api/planning/export/pdf/animateur/a%2F1',
      'planning.pdf',
      PLANNING,
      'application/pdf',
    );
    expect(api.post).toHaveBeenCalledWith('/api/planning/envoi/animateur/a%2F1', null);
  });
});
