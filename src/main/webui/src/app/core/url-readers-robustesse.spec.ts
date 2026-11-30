import { convertToParamMap } from '@angular/router';
import { describe, expect, it } from 'vitest';

import { parseDateKey } from './date-utils';
import { readImportedIds } from './imported-rows';
import { readSort } from './view-query-params';
import { parseFenetres } from './horaire-stand';
import { readNeverReminded, readModeAccuses } from '../pages/animateurs/confirmation-filter';
import { readRosterView } from '../pages/animateurs/animateur-roster';
import { readOngletAnimateurs } from '../pages/animateurs/animateurs-onglet';
import { readOptionalAxes } from '../pages/animateur-fiche/radar';
import { readSection } from '../pages/animateur-fiche/animateur-fiche';
import { readInstant as readInstantCarte } from '../pages/carte-jour/carte-jour';
import { readPorteeCharge } from '../pages/carte-jour/charge-emplacement';
import { readComparerView } from '../pages/comparer-editions/comparer-page';
import { readFiltreSieges } from '../pages/calendar-day/calendar-day-vue';
import {
  readDay,
  readEchangesTab,
  readListFilter,
  readMeasure,
  readToArbitrate,
} from '../pages/echanges/echanges-filter';
import { readStatisticsPeriod } from '../pages/echanges/statistics-format';
import { readOngletEspace } from '../pages/espace-animateur/espace-onglets';
import { readOngletFichiers } from '../pages/fichiers/fichiers';
import { readOnglet as readOngletDiagnostic } from '../pages/diagnostic/diagnostic';
import {
  readDisponibilitesTab,
  readPendingOnly,
} from '../pages/disponibilites/declarations-filter';
import {
  readActorFilter,
  readHistoriqueTab,
  readInstant as readInstantHistorique,
  readNatureFilter,
  readOutcomeFilter,
} from '../pages/historique/historique';
import { parseTsv } from '../pages/imports/collage';
import { readImportCard } from '../pages/imports/imports';
import { lireFiltre, readView as readVueFragilite } from '../pages/fragilite/fragilite';
import { readAxe, readOngletPlanning, readView as readVueJournee } from '../pages/journee/journee';
import { readOngletParametres } from '../pages/parametres/parametres';
import { readFiltreEnvois, readJourEnvois } from '../pages/publication/envois';
import { readTypologiesParam } from '../pages/competences/grille-competences';
import { readGridSpan } from '../pages/planning-grille/jours-grille';
import { readOngletDiffuser } from '../pages/publication/onglet';
import { readDensiteStand, readStandView } from '../pages/planning-stand/planning-stand';
import { readOngletDebug } from '../pages/debug/debug';
import { readOngletRegles } from '../pages/regles/regles';
import { readComparison } from '../pages/versions/versions';
import { readRecipientSort } from '../pages/publication/publication-diff';
import { readEtatsParam } from '../pages/typologies/usage-typologies';
import { readMesuresView } from '../pages/mesures/mesures-page';
import {
  readDensitePersonne,
  readHoursSource,
  readPersonView,
} from '../pages/planning-personne/planning-personne';
import { readOngletStands } from '../pages/stands/stands-onglet';
import { parseFenetresSaisie } from '../pages/consignes/consignes';
import { parseVacations } from '../pages/creneaux/gabarits';
import { readAnimateurDraft } from '../pages/animateurs/animateur-brouillon';
import { readConsigneDraft } from '../pages/consignes/consigne-brouillon';
import { readStandDraft } from '../pages/stands/stand-brouillon';
import { readContrainteDraft } from '../pages/ad-hoc-constraints/ad-hoc-constraint-form-dialog';

/**
 * The readers of the address bar (and of what a browser stores) fed what nobody writes on purpose:
 * a screen must never fail on a hand-edited link, an old bookmark or a corrupted storage. Each
 * reader gets the same absurd values — null, empty, control characters, a huge string, an impossible
 * date, a number out of range, a prototype key — and may answer anything but throw. The inputs are
 * a fixed list: the spec replays the same on every run.
 */
const ABSURD: (string | null)[] = [
  null,
  '',
  ' ',
  '\u0000',
  'a\u0000b',
  '\u202E\u200B\r\n\t',
  '\uD800',
  '😀é',
  'x'.repeat(100_000),
  '2027-02-30',
  '0000-00-00',
  '9999-12-31',
  '+999999999-12-31',
  '2027-07-01T99:00:00Z',
  '25:61',
  '-1',
  '0',
  '9007199254740993',
  '1e999',
  'NaN',
  'Infinity',
  '__proto__',
  'constructor',
  'toString',
  'hasOwnProperty',
  '%',
  '%E0%A4%A',
  'true',
  'null',
  'undefined',
  '[]',
  '{}',
  '[1,',
  'a,b,,c,,,',
  ','.repeat(10_000),
  'a|b|c',
  '../../x',
  '<script>alert(1)</script>',
];

const ABSURD_RAW: unknown[] = [
  ...ABSURD,
  undefined,
  0,
  -1,
  NaN,
  Infinity,
  true,
  [],
  [null],
  {},
  { id: null },
  { __proto__: { id: 'x' } },
  [[[[[[[[[[1]]]]]]]]]],
  () => 1,
  Symbol('x'),
  {
    toString: () => {
      throw new Error('boom');
    },
  },
];

type Reader = [string, (value: string | null) => unknown];

const SINGLE: Reader[] = [
  ['parseDateKey', (v) => parseDateKey(v ?? '')],
  ['readImportedIds', readImportedIds],
  ['parseFenetres', (v) => parseFenetres(v ?? '')],
  ['parseFenetresSaisie', (v) => parseFenetresSaisie(v ?? '')],
  ['parseVacations', (v) => parseVacations(v ?? '')],
  ['parseTsv', (v) => parseTsv(v ?? '')],
  ['readNeverReminded', readNeverReminded],
  ['readOngletAnimateurs', readOngletAnimateurs],
  ['readOptionalAxes', readOptionalAxes],
  ['readSection', readSection],
  ['readInstantCarte', readInstantCarte],
  ['readPorteeCharge', readPorteeCharge],
  ['readComparerView', readComparerView],
  ['readFiltreSieges', readFiltreSieges],
  ['readEchangesTab', readEchangesTab],
  ['readToArbitrate', readToArbitrate],
  ['readMeasure', readMeasure],
  ['readDay', readDay],
  ['readOngletEspace', readOngletEspace],
  ['readOngletFichiers', readOngletFichiers],
  ['readOngletDiagnostic', readOngletDiagnostic],
  ['readPendingOnly', readPendingOnly],
  ['readDisponibilitesTab', readDisponibilitesTab],
  ['readHistoriqueTab', readHistoriqueTab],
  ['readActorFilter', readActorFilter],
  ['readOutcomeFilter', readOutcomeFilter],
  ['readNatureFilter', readNatureFilter],
  ['readInstantHistorique', readInstantHistorique],
  ['readImportCard', readImportCard],
  ['readVueFragilite', readVueFragilite],
  ['lireFiltre', lireFiltre],
  ['readAxe', readAxe],
  ['readVueJournee', readVueJournee],
  ['readOngletPlanning', readOngletPlanning],
  ['readOngletParametres', readOngletParametres],
  ['readFiltreEnvois', readFiltreEnvois],
  ['readJourEnvois', readJourEnvois],
  ['readTypologiesParam', (v) => readTypologiesParam(v, ['a', 'b'])],
  ['readGridSpan', readGridSpan],
  ['readOngletDiffuser', readOngletDiffuser],
  ['readDensiteStand', readDensiteStand],
  ['readStandView', readStandView],
  ['readOngletDebug', readOngletDebug],
  ['readOngletRegles', readOngletRegles],
  ['readComparison', readComparison],
  ['readRecipientSort', readRecipientSort],
  ['readEtatsParam', readEtatsParam],
  ['readMesuresView', readMesuresView],
  ['readDensitePersonne', readDensitePersonne],
  ['readHoursSource', readHoursSource],
  ['readPersonView', readPersonView],
  ['readOngletStands', readOngletStands],
  ['readStatisticsPeriod', (v) => readStatisticsPeriod(v, v, v)],
  ['readModeAccuses', (v) => readModeAccuses(v, v, v)],
];

describe('URL and storage readers', () => {
  for (const [name, read] of SINGLE) {
    it(`${name} never throws on an absurd value`, () => {
      for (const value of ABSURD) {
        // parseDateKey may answer an invalid Date; the contract here is only « no exception ».
        expect(() => read(value), `${name}(${JSON.stringify(value)?.slice(0, 40)})`).not.toThrow();
      }
    });
  }

  it('the readers of a whole ParamMap never throw on absurd keys and values', () => {
    const keys = [
      'sort',
      'dir',
      'q',
      'onglet',
      'vue',
      'mode',
      'jour',
      'date',
      'silence',
      'envoi',
      'confirmation',
      'statuts',
      'prevalidee',
      'dirigees',
      'stand',
      'contrainte',
      'telephone',
      'souhait',
      'typologie',
      'relance',
    ];
    for (const value of ABSURD) {
      const params = convertToParamMap(Object.fromEntries(keys.map((k) => [k, value ?? ''])));
      expect(() => readSort(params)).not.toThrow();
      expect(() => readRosterView(params)).not.toThrow();
      expect(() => readListFilter(params)).not.toThrow();
    }
    for (const key of ['__proto__', 'constructor', 'toString']) {
      const params = convertToParamMap({ [key]: 'x' });
      expect(() => readSort(params)).not.toThrow();
      expect(() => readRosterView(params)).not.toThrow();
      expect(() => readListFilter(params)).not.toThrow();
    }
  });

  it('the drafts read back from a corrupted storage are refused, never thrown', () => {
    for (const raw of ABSURD_RAW) {
      expect(() => readAnimateurDraft(raw, null)).not.toThrow();
      expect(() => readAnimateurDraft(raw, 'x')).not.toThrow();
      expect(() => readConsigneDraft(raw)).not.toThrow();
      expect(() => readStandDraft(raw, null)).not.toThrow();
      expect(() => readContrainteDraft(raw, null)).not.toThrow();
    }
  });
});
