// The dress rehearsal: one invented festival, played from its import to the
// edition of the year after, on ONE database that nothing resets in between.
// Every other spec checks a screen or a rule on a base of its own; what only
// this one can see is what an act leaves to the next — a declaration the solve
// must respect, a swap the publication must announce, a day already worked
// that the rain must not rewrite.
//
// The festival is the showcase's (`vitrine-fete-du-jeu-de-pierrefeuille.yaml`:
// 72 animateurs, a third of them minors, 11 without an address, 25 stands, two
// weeks), imported as it is. The clock is simulated from the first act to the
// last, hence the dates written here as they stand in the file.
//
// Where two people act at the same time, the calls really leave together: each
// race states what must hold whichever of the two wins.
//
// @repetition in the title: `repetition.yml` plays it every week and on a pull
// request that changes it, never the ordinary suite.

import {
  APIRequestContext,
  APIResponse,
  Playwright,
  devices,
  expect,
  test,
} from '@playwright/test';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import {
  MOT_DE_PASSE_ADMIN,
  contexteAdmin,
  lancerSolve,
  nombreDeMails,
  ouvrirSessionEspace,
  planEnregistre,
} from './support';
import { repartirDeLaReference } from './reference';

const FIXTURE = join(
  process.cwd(),
  '..',
  'resources',
  'scenarios',
  'vitrine-fete-du-jeu-de-pierrefeuille.yaml',
);

const AVANT = '2027-06-14';
const JOUR_ABSENCE = '2027-08-11';
const VEILLE_PLUIE = '2027-08-12';
const JOUR_PLUIE = '2027-08-13';

/** Enough for the showcase to reach zero hard on a CI runner, as `generer-dump.sh` does in 40. */
const SOLVE_SECONDS = 60;

interface Person {
  id: string;
  prenom: string;
  email?: string | null;
  accessToken: string;
  joursIndisponibles: string[];
}

interface Seat {
  id: string;
  stand: { id: string } | null;
  creneau: { id: number; date: string; heureDebut: string; heureFin: string } | null;
  animateur: { id: string } | null;
  heureDebutEffective?: string | null;
  heureFinEffective?: string | null;
}

interface SwapRequest {
  id: string;
  statut: string;
  creneauId: number;
  standId: string;
  demandeurId: string;
  cibleId: string;
  prevalidationOk: boolean | null;
}

test.describe('la fête du jeu, de l’import à l’année suivante @repetition', () => {
  test.describe.configure({ mode: 'serial', timeout: 6 * 60_000 });

  let reference: APIRequestContext;
  /** The organiser, and a second one on another machine. */
  let admin: APIRequestContext;
  let second: APIRequestContext;
  let edition: string;
  let people: Person[];
  const espaces = new Map<string, APIRequestContext>();
  let newContext: () => Promise<APIRequestContext>;

  async function organiser(playwright: Playwright, baseURL: string): Promise<APIRequestContext> {
    const context = await playwright.request.newContext({
      baseURL,
      extraHTTPHeaders: { 'X-Edition-Id': edition },
      timeout: 120_000,
    });
    const login = await context.post('/j_security_check', {
      form: { j_username: 'admin', j_password: MOT_DE_PASSE_ADMIN },
      maxRedirects: 0,
    });
    expect(login.status()).toBe(302);
    return context;
  }

  async function json<T>(answer: Promise<APIResponse>): Promise<T> {
    const response = await answer;
    expect(response.ok(), `${response.url()} : ${response.status()} ${await response.text()}`).toBe(
      true,
    );
    return (await response.json()) as T;
  }

  /** A refusal is an answer; a 5xx is a crash, whoever lost the race. */
  async function noCrash(...answers: APIResponse[]): Promise<void> {
    for (const answer of answers) {
      expect(answer.status(), `${answer.url()} : ${await answer.text()}`).toBeLessThan(500);
    }
  }

  async function setClock(dateDuJour: string | null, heureDuJour: string | null): Promise<void> {
    await json(reference.put('/api/horloge', { data: { dateDuJour, heureDuJour } }));
  }

  async function plan(): Promise<Seat[]> {
    return (await planEnregistre(admin, { timeout: 60_000 })).postes as unknown as Seat[];
  }

  async function readPeople(): Promise<Person[]> {
    return json<Person[]>(admin.get('/api/animateurs'));
  }

  function person(id: string): Person {
    return people.find((candidate) => candidate.id === id) as Person;
  }

  /** The espace of one person, opened once with the code they received, then kept. */
  async function espace(id: string): Promise<APIRequestContext> {
    let context = espaces.get(id);
    if (!context) {
      context = await newContext();
      await ouvrirSessionEspace(context, person(id).accessToken, person(id).email as string);
      espaces.set(id, context);
    }
    return context;
  }

  const route = (id: string, suffix = '') =>
    `/api/espace-animateur/${person(id).accessToken}${suffix}`;

  const start = (seat: Seat) => seat.heureDebutEffective ?? seat.creneau?.heureDebut ?? '';
  const end = (seat: Seat) => {
    const written = seat.heureFinEffective ?? seat.creneau?.heureFin ?? '';
    return written.startsWith('00:00') ? '24:00' : written;
  };

  const held = (seats: Seat[], id: string) => seats.filter((seat) => seat.animateur?.id === id);

  /** Who sits where, comparable from one act to the next. */
  const signature = (seats: Seat[]) =>
    seats
      .map((seat) => `${seat.stand?.id}@${seat.creneau?.id}:${start(seat)}=${seat.animateur?.id}`)
      .sort((a, b) => a.localeCompare(b));

  /** What no act may leave behind: somebody in two places, or seated on a day off. */
  async function planStandsUp(seats: Seat[]): Promise<void> {
    const wrong: string[] = [];
    for (const someone of await readPeople()) {
      const theirs = held(seats, someone.id).sort((a, b) =>
        `${a.creneau?.date} ${start(a)}`.localeCompare(`${b.creneau?.date} ${start(b)}`),
      );
      theirs.forEach((seat, index) => {
        if (someone.joursIndisponibles.includes(seat.creneau?.date as string)) {
          wrong.push(`${someone.id} assis un jour d'absence, le ${seat.creneau?.date}`);
        }
        const next = theirs[index + 1];
        if (next && next.creneau?.date === seat.creneau?.date && start(next) < end(seat)) {
          wrong.push(`${someone.id} à deux endroits le ${seat.creneau?.date} à ${start(next)}`);
        }
      });
    }
    expect(wrong).toEqual([]);
  }

  /** Publishes, and checks each addressee got one mail and nobody was lost on the way. */
  async function publish(): Promise<{ envoyes: number; sansEmail: string[] }> {
    const preview = await json<{ destinataires: { animateurId: string; email: string | null }[] }>(
      admin.get('/api/planning/publication'),
    );
    const addressees = preview.destinataires.filter((recipient) => recipient.email);
    const before = await Promise.all(
      addressees.map((recipient) => nombreDeMails(admin, recipient.email as string)),
    );
    const report = await json<{ envoyes: number; sansEmail: string[]; echecs: string[] }>(
      admin.post('/api/planning/publication', { data: {}, timeout: 300_000 }),
    );
    expect(report.echecs).toEqual([]);
    expect(report.envoyes).toBe(addressees.length);
    expect(report.sansEmail).toHaveLength(preview.destinataires.length - addressees.length);
    await expect
      .poll(async () => {
        const now = await Promise.all(
          addressees.map((recipient) => nombreDeMails(admin, recipient.email as string)),
        );
        return addressees.filter((_, index) => now[index] !== before[index] + 1).length;
      })
      .toBe(0);
    return report;
  }

  test.beforeAll(async ({ playwright }, testInfo) => {
    const baseURL = testInfo.project.use.baseURL as string;
    reference = await contexteAdmin(playwright, baseURL);
    await repartirDeLaReference(reference);
    await setClock(AVANT, '09:00');
    newContext = () => playwright.request.newContext({ baseURL, timeout: 60_000 });

    const imported = await json<{ editionId: string }>(
      reference.post('/api/reference-data/import-scenario-fichier', {
        headers: { 'Content-Type': 'application/x-yaml' },
        data: readFileSync(FIXTURE, 'utf8'),
        timeout: 60_000,
      }),
    );
    edition = imported.editionId;
    await json(reference.put(`/api/editions/${edition}/active`));
    admin = await organiser(playwright, baseURL);
    second = await organiser(playwright, baseURL);
    people = await readPeople();
  });

  test.afterAll(async () => {
    // The clock survives the reference (see passe-fige.spec.ts).
    try {
      await setClock(null, null);
    } finally {
      await repartirDeLaReference(reference);
      await Promise.all(
        [reference, admin, second, ...espaces.values()].map((context) => context?.dispose()),
      );
    }
  });

  test('acte 1 : le festival est importé en entier', async () => {
    expect(people).toHaveLength(72);
    expect(people.filter((someone) => someone.email)).toHaveLength(61);
    expect(await json<unknown[]>(admin.get('/api/stands'))).toHaveLength(25);
  });

  test('acte 2 : chacun déclare ses jours, l’organisateur tranche', async () => {
    await json(
      admin.put('/api/disponibilites/configuration', {
        data: { collecteOuverte: true, prevenirAnimateurs: false, relanceAutomatique: false },
      }),
    );
    const invitations = await json<{ envoyes: number; sansEmail: string[]; echecs: string[] }>(
      admin.post('/api/disponibilites/invitations', { data: { destinataires: 'NOT_YET_INVITED' } }),
    );
    expect(invitations.echecs).toEqual([]);
    expect(invitations.envoyes).toBe(61);
    expect(invitations.sansEmail).toHaveLength(11);

    // Ten people free today to decide, all sending at the same time.
    const declaring = people
      .filter((someone) => someone.email && someone.joursIndisponibles.length === 0)
      .slice(0, 10);
    expect(declaring).toHaveLength(10);
    const day = (index: number) => `2027-08-${String(10 + index).padStart(2, '0')}`;
    await Promise.all(
      declaring.map(async (someone, index) => {
        const theirs = await espace(someone.id);
        await json(
          theirs.post(route(someone.id, '/disponibilites'), {
            data: { joursIndisponibles: [day(index)], souhaits: [], commentaire: 'Mariage' },
          }),
        );
      }),
    );

    const declarations = await json<{ id: string; animateurId: string; statut: string }[]>(
      admin.get('/api/disponibilites'),
    );
    const pending = declaring.map((someone) =>
      declarations.find((declaration) => declaration.animateurId === someone.id),
    );
    expect(pending.every(Boolean), 'aucune déclaration perdue').toBe(true);

    // The last one is refused; the first is decided by both organisers at once.
    const [first, ...others] = pending as { id: string }[];
    const refused = others.pop() as { id: string };
    const apply = (who: APIRequestContext, id: string) =>
      who.post(`/api/disponibilites/${id}/application`, { data: {} });
    const both = await Promise.all([apply(admin, first.id), apply(second, first.id)]);
    await noCrash(...both);
    expect(both.filter((answer) => answer.ok())).toHaveLength(1);
    for (const declaration of others) {
      const applied = await apply(admin, declaration.id);
      expect(applied.ok(), await applied.text()).toBe(true);
    }
    const refusal = await admin.post(`/api/disponibilites/${refused.id}/refus`, {
      data: { commentaire: 'Trop peu de monde ce jour-là' },
    });
    expect(refusal.ok(), await refusal.text()).toBe(true);

    people = await readPeople();
    declaring.forEach((someone, index) => {
      expect(person(someone.id).joursIndisponibles).toEqual(index < 9 ? [day(index)] : []);
    });
  });

  test('acte 3 : le planning se calcule et tient les absences déclarées', async () => {
    const job = await lancerSolve(admin, SOLVE_SECONDS);
    expect(job.result?.diagnostic.hardScore).toBe(0);
    const seats = await plan();
    await planStandsUp(seats);
    const onDayOff = seats.filter(
      (seat) =>
        seat.animateur &&
        person(seat.animateur.id).joursIndisponibles.includes(seat.creneau?.date as string),
    );
    expect(onDayOff.map((seat) => seat.id)).toEqual([]);
  });

  test('acte 4 : publié, chacun retrouve son planning, au téléphone aussi', async ({ browser }) => {
    await publish();
    const seats = await plan();
    const busiest = people
      .filter((someone) => someone.email)
      .sort((a, b) => held(seats, b.id).length - held(seats, a.id).length)[0];
    const theirs = await espace(busiest.id);

    const view = await json<{ postes: { creneauId: number; standId: string }[] }>(
      theirs.get(route(busiest.id)),
    );
    const key = (creneau: number | undefined, stand: string | undefined) => `${creneau}@${stand}`;
    expect(view.postes.map((poste) => key(poste.creneauId, poste.standId)).sort()).toEqual(
      held(seats, busiest.id)
        .map((seat) => key(seat.creneau?.id, seat.stand?.id))
        .sort(),
    );
    const ics = await (await theirs.get(route(busiest.id, '/planning.ics'))).text();
    expect(ics.match(/BEGIN:VEVENT/g)?.length).toBeGreaterThanOrEqual(view.postes.length);
    const pdf = await theirs.get(route(busiest.id, '/planning.pdf'));
    expect((await pdf.body()).subarray(0, 5).toString()).toBe('%PDF-');

    const phone = await browser.newContext({
      ...devices['Pixel 7'],
      storageState: await theirs.storageState(),
    });
    const page = await phone.newPage();
    await page.goto(`/animateur/${busiest.accessToken}`);
    await expect(page.getByText(busiest.prenom).first()).toBeVisible();
    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    );
    expect(overflow, 'rien ne dépasse de l’écran').toBeLessThanOrEqual(0);
    await phone.close();
  });

  test('acte 5 : la foire aux échanges, quand deux personnes décident en même temps', async () => {
    await json(admin.put('/api/echanges/configuration', { data: { foireOuverte: true } }));
    const before = await plan();

    // Pairs who hold a seat each on the same timeslot; a person serves once.
    const wanted = 12;
    const used = new Set<string>();
    const requests: SwapRequest[] = [];
    const reachable = before.filter((seat) => seat.animateur && person(seat.animateur.id).email);
    for (const mine of reachable) {
      if (requests.length === wanted) {
        break;
      }
      const me = mine.animateur?.id as string;
      const other = reachable.find(
        (seat) =>
          seat.creneau?.id === mine.creneau?.id &&
          seat.stand?.id !== mine.stand?.id &&
          seat.animateur?.id !== me &&
          !used.has(seat.animateur?.id as string),
      );
      if (used.has(me) || !other) {
        continue;
      }
      const them = other.animateur?.id as string;
      const [request] = await json<SwapRequest[]>(
        (await espace(me)).post(route(me, '/demandes'), {
          data: [
            { creneauId: mine.creneau?.id, standId: mine.stand?.id, cibleId: them, motif: 'Essai' },
          ],
        }),
      );
      used.add(me);
      used.add(them);
      if (!request.prevalidationOk) {
        continue;
      }
      const agreed = await (
        await espace(them)
      ).post(route(them, `/demandes-recues/${request.id}/accord`));
      expect(agreed.ok(), await agreed.text()).toBe(true);
      requests.push(request);
    }
    expect(requests.length).toBeGreaterThanOrEqual(6);

    // Half are withdrawn while the organiser accepts them, a little later each
    // time so that the withdrawal lands before, during and after the write; the
    // other half are accepted by both organisers at once.
    const accept = (who: APIRequestContext, id: string) =>
      who.post(`/api/echanges/${id}/acceptation`, { data: {} });
    for (const [index, request] of requests.entries()) {
      if (index % 2 === 0) {
        const theirs = await espace(request.demandeurId);
        const [accepted, withdrawn] = await Promise.all([
          accept(admin, request.id),
          new Promise((resolve) => setTimeout(resolve, index * 15)).then(() =>
            theirs.post(route(request.demandeurId, `/demandes/${request.id}/annulation`)),
          ),
        ]);
        await noCrash(accepted, withdrawn);
        expect(
          accepted.ok() && withdrawn.ok(),
          'acceptée et annulée à la fois : une des deux réponses ment',
        ).toBe(false);
      } else {
        const both = await Promise.all([accept(admin, request.id), accept(second, request.id)]);
        await noCrash(...both);
        expect(both.filter((answer) => answer.ok())).toHaveLength(1);
      }
    }

    // Whoever won, the plan says what the request says.
    const after = await plan();
    const decided = await json<SwapRequest[]>(admin.get('/api/echanges'));
    for (const request of requests) {
      const seatOf = (id: string) =>
        after.find((seat) => seat.creneau?.id === request.creneauId && seat.animateur?.id === id)
          ?.stand?.id;
      const statut = decided.find((candidate) => candidate.id === request.id)?.statut;
      expect(['ACCEPTEE', 'ANNULEE']).toContain(statut);
      expect(
        seatOf(request.cibleId) === request.standId,
        `demande ${statut} : le planning doit dire la même chose`,
      ).toBe(statut === 'ACCEPTEE');
    }
    await planStandsUp(after);
    await publish();
  });

  test('acte 6 : le jour J, une absence et un remplacement en même temps', async () => {
    await setClock(JOUR_ABSENCE, '09:00');
    const before = await plan();
    const today = before.filter((seat) => seat.creneau?.date === JOUR_ABSENCE && seat.animateur);
    // An accepted swap locks the two people on their slot: somebody it left alone.
    const locks = await json<{ animateurId: string | null }[]>(admin.get('/api/verrouillages'));
    const locked = new Set(locks.map((lock) => lock.animateurId));
    const absent = [...new Set(today.map((seat) => seat.animateur?.id as string))].find(
      (id) => !locked.has(id),
    ) as string;
    expect(absent, 'quelqu’un de service ce jour-là, sans verrou').toBeTruthy();
    const seat = held(today, absent)[0];

    // Who could take the seat, asked while it is still held.
    const suggestions = (id: string) =>
      json<{ suggestions: { animateurId: string; violationsIntroduites: unknown[] }[] }>(
        admin.get(`/api/postes/${encodeURIComponent(id)}/suggestions`),
      );
    const candidate = (await suggestions(seat.id)).suggestions[0]?.animateurId;
    expect(candidate, 'une personne libre pour remplacer').toBeTruthy();

    const place = (who: APIRequestContext, id: string, someone: string, occupant?: string) =>
      who.post(
        `/api/postes/${encodeURIComponent(id)}/affectation?animateurId=${someone}` +
          (occupant ? `&occupant=${occupant}` : ''),
      );
    const [replacement, absence] = await Promise.all([
      place(second, seat.id, candidate, absent),
      admin.post('/api/jour-j/absences', { data: { animateurId: absent, raison: 'Malade' } }),
    ]);
    await noCrash(replacement, absence);
    expect(absence.ok(), await absence.text()).toBe(true);

    const during = await plan();
    expect(held(during, absent).filter((s) => s.creneau?.date === JOUR_ABSENCE)).toEqual([]);
    if (replacement.ok()) {
      expect(
        during.find((s) => s.id === seat.id)?.animateur?.id,
        'un remplacement confirmé ne disparaît pas',
      ).toBe(candidate);
    }

    // The seats the absence freed find somebody, one at a time, where anybody is free.
    const freed = held(today, absent).map((s) => s.id);
    for (const id of freed) {
      if ((await plan()).find((s) => s.id === id)?.animateur) {
        continue;
      }
      const best = (await suggestions(id)).suggestions[0]?.animateurId;
      if (best) {
        const placed = await place(admin, id, best);
        expect(placed.ok(), await placed.text()).toBe(true);
      }
    }
    const repaired = await plan();
    expect(
      repaired.some((s) => freed.includes(s.id) && s.animateur),
      'au moins un siège libéré repris',
    ).toBe(true);
    await planStandsUp(repaired);
    await publish();
  });

  test('acte 7 : la pluie ferme l’après-midi, les jours passés ne bougent pas', async () => {
    await setClock(VEILLE_PLUIE, '20:00');
    const before = await plan();
    const rain = {
      dates: [JOUR_PLUIE],
      fermetureDebut: '14:00',
      fermetureFin: '18:00',
      motif: 'Orage annoncé',
    };
    const both = await Promise.all([
      admin.post('/api/consignes', { data: rain }),
      second.post('/api/consignes', { data: rain }),
    ]);
    await noCrash(...both);
    expect(both.some((answer) => answer.ok())).toBe(true);
    const state = await json<{ consignes: { date: string }[] }>(admin.get('/api/consignes'));
    expect(state.consignes.filter((consigne) => consigne.date === JOUR_PLUIE)).toHaveLength(1);

    const job = await lancerSolve(admin, SOLVE_SECONDS);
    expect(job.result?.diagnostic.hardScore).toBe(0);
    const after = await plan();
    await planStandsUp(after);
    const underRain = after.filter(
      (seat) =>
        seat.creneau?.date === JOUR_PLUIE && start(seat) < '18:00' && end(seat) > '14:00:00',
    );
    expect(underRain.map((seat) => `${seat.stand?.id} ${start(seat)}-${end(seat)}`)).toEqual([]);
    const past = (seats: Seat[]) =>
      signature(seats.filter((seat) => (seat.creneau?.date as string) < VEILLE_PLUIE));
    expect(past(after)).toEqual(past(before));
    await publish();
  });

  test('acte 8 : tout le monde ouvre son planning à la même minute', async () => {
    const reachable = people.filter((someone) => someone.email);
    const seats = await plan();
    const times: number[] = [];
    await Promise.all(
      reachable.map(async (someone) => {
        const theirs = await espace(someone.id);
        const started = Date.now();
        const [view, ics] = await Promise.all([
          theirs.get(route(someone.id)),
          theirs.get(route(someone.id, '/planning.ics')),
        ]);
        times.push(Date.now() - started);
        expect([view.status(), ics.status()]).toEqual([200, 200]);
        const { postes } = (await view.json()) as { postes: unknown[] };
        expect(postes.length, someone.id).toBe(held(seats, someone.id).length);
      }),
    );
    times.sort((a, b) => a - b);
    const slowest = times[times.length - 1];
    console.log(
      `${reachable.length} personnes : médiane ${times[times.length >> 1]} ms, max ${slowest} ms`,
    );
    expect(slowest).toBeLessThan(15_000);
  });

  test('acte 9 : la base est perdue puis rendue, personne ne s’en aperçoit', async () => {
    const before = signature(await plan());
    const requests = await json<SwapRequest[]>(admin.get('/api/echanges'));
    const someone = people.find((candidate) => espaces.has(candidate.id)) as Person;
    const mails = await nombreDeMails(admin, someone.email as string);
    const dump = await (await reference.get('/api/database/export')).text();

    // A published edition does not empty by accident: the structure is unlocked first.
    const refused = await admin.post('/api/planning/reset');
    expect(refused.status(), await refused.text()).toBe(409);
    expect(signature(await plan())).toEqual(before);
    const unlocked = await admin.put('/api/editions/courant/deblocage-structure');
    expect(unlocked.ok(), await unlocked.text()).toBe(true);
    const reset = await admin.post('/api/planning/reset');
    expect(reset.ok(), await reset.text()).toBe(true);
    expect((await plan()).filter((seat) => seat.animateur)).toEqual([]);

    const restored = await reference.post('/api/database/import', {
      headers: { 'Content-Type': 'text/plain' },
      data: dump,
      timeout: 120_000,
    });
    expect(restored.ok(), await restored.text()).toBe(true);
    expect(signature(await plan())).toEqual(before);
    expect(await json<SwapRequest[]>(admin.get('/api/echanges'))).toHaveLength(requests.length);
    // The link received by mail still opens the same planning, and nobody is told twice.
    expect((await readPeople()).find((p) => p.id === someone.id)?.accessToken).toBe(
      someone.accessToken,
    );
    expect(await nombreDeMails(admin, someone.email as string)).toBe(mails);
    // A dump carries no live session, on purpose: a new code is asked for, on the same link.
    const stale = await (await espace(someone.id)).get(route(someone.id));
    expect(stale.status()).toBe(401);
    espaces.clear();
    const view = await (await espace(someone.id)).get(route(someone.id));
    expect(view.status()).toBe(200);
    const preview = await json<{ nombreConcernes: number }>(admin.get('/api/planning/publication'));
    expect(preview.nombreConcernes, 'rien à annoncer de nouveau').toBe(0);
  });

  test('acte 10 : l’année suivante repart de celle-ci sans y toucher', async () => {
    const before = signature(await plan());
    const next = await json<{ id: string }>(
      reference.post(`/api/editions/${edition}/dupliquer`, {
        data: { nom: 'Fête du jeu de Pierrefeuille 2028' },
      }),
    );
    const there = { headers: { 'X-Edition-Id': next.id } };
    const renewed = await json<Person[]>(admin.get('/api/animateurs', there));
    expect(renewed).toHaveLength(72);
    const tokens = new Set(people.map((someone) => someone.accessToken));
    expect(renewed.filter((someone) => tokens.has(someone.accessToken))).toEqual([]);
    const seats = (await planEnregistre(admin, there)).postes as unknown as Seat[];
    expect(seats.filter((seat) => seat.animateur)).toEqual([]);

    await json(reference.put(`/api/editions/${next.id}/active`));
    // Last year's link closes cleanly: a refusal, never a crash.
    const someone = people.find((candidate) => espaces.has(candidate.id)) as Person;
    const old = await (await espace(someone.id)).get(route(someone.id));
    await noCrash(old);
    expect(old.ok()).toBe(false);
    expect(signature(await plan())).toEqual(before);
  });
});
