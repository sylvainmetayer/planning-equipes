// Setup file of every spec (`angular.json`, `test.options.setupFiles`).
//
// The unit-test builder runs Vitest without isolation: the spec files of one
// worker share a single jsdom window and a single module graph. Whatever a
// spec leaves behind — a stubbed `location`, a spy on a getter, an edition in
// memory or in storage, an address — is what the next file starts from, and
// which file comes next depends on how the run was split. So each test starts
// from a clean browser here; a spec sets the state it needs and no longer
// tidies up what this file resets.

import { beforeEach, vi } from 'vitest';
import { clearStoredEditionId } from '../edition-courante';

beforeEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  clearStoredEditionId();
  localStorage.clear();
  sessionStorage.clear();
  history.replaceState(null, '', '/');
});
