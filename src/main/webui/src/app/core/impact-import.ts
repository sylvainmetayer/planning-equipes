// The wording of the scenario-import confirmation, kept apart from both the
// service that shows it and the page that used to own it, so it stays a pure
// function testable without any of them.

import { ApercuImport, ImpactImport } from './models';

/** Names spelled out before « et N autre(s) ». */
const NOMS_DETAILLES = 8;

/**
 * The confirmation message of a scenario import, built from the server-side
 * impact counts: what gets replaced, what disappears with it, what stays.
 * With `impact` null (the counting call failed), a generic warning remains —
 * counting is comfort, never the safety net itself.
 */
export function messageImpactImport(
  impact: ImpactImport | null,
  intitule: string,
  avecInstantane = true,
): string {
  const lignes: string[] = [
    $localize`:@@dataSetup.impact.base:Cette action va ${intitule}:action: : les stands et animateurs absents du fichier sont supprimés, avec leurs demandes d'échange, sessions et codes d'accès.`,
  ];
  if (impact) {
    lignes.push(
      $localize`:@@dataSetup.impact.referentiel:Actuellement : ${impact.animateurs}:animateurs: animateur(s) et ${impact.stands}:stands: stand(s).`,
    );
    if (impact.planningResolu) {
      lignes.push(
        avecInstantane
          ? $localize`:@@dataSetup.impact.planning:Le planning calculé (${impact.postes}:postes: affectation(s)) sera effacé, ainsi que ${impact.verrous}:verrous: verrouillage(s) ; une version sera enregistrée automatiquement avant l'import.`
          : $localize`:@@dataSetup.impact.planningSansInstantane:Le planning calculé de cette édition (${impact.postes}:postes: affectation(s)) sera effacé, ainsi que ${impact.verrous}:verrous: verrouillage(s).`,
      );
    }
    if (impact.demandesEchange > 0) {
      lignes.push(
        $localize`:@@dataSetup.impact.demandes:${impact.demandesEchange}:demandes: demande(s) d'échange (dont ${impact.demandesEnAttente}:enAttente: en attente) seront perdues si leurs créneaux sont remplacés ou leurs animateurs supprimés.`,
      );
    }
  }
  return lignes.join(' ');
}

/**
 * What the file brings, said before what it replaces: « le fichier porte N
 * stands (X nouveaux, Y supprimés : …) », the same for the animateurs. The
 * removed ones are named — `nomAnimateur` turns an id into the name this
 * browser knows, the id itself otherwise. A confirmation is never logged, so
 * it may name people.
 */
export function messageApercuImport(
  apercu: ApercuImport,
  nomAnimateur: (id: string) => string = (id) => id,
): string {
  const standsSupprimes = apercu.standsSupprimes.length;
  const animateursSupprimes = apercu.animateursSupprimes.length;
  const lignes = [
    $localize`:@@dataSetup.apercu.stands:Le fichier porte ${apercu.stands}:stands: stand(s) (${apercu.standsNouveaux}:nouveaux: nouveau(x), ${standsSupprimes}:supprimes: supprimé(s)).`,
    $localize`:@@dataSetup.apercu.animateurs:Il porte ${apercu.animateurs}:animateurs: animateur(s) (${apercu.animateursNouveaux}:nouveaux: nouveau(x), ${animateursSupprimes}:supprimes: supprimé(s)).`,
  ];
  if (standsSupprimes > 0) {
    lignes.push(
      $localize`:@@dataSetup.apercu.standsSupprimes:Stands supprimés : ${noms(apercu.standsSupprimes)}:noms:.`,
    );
  }
  if (animateursSupprimes > 0) {
    lignes.push(
      $localize`:@@dataSetup.apercu.animateursSupprimes:Animateurs supprimés : ${noms(apercu.animateursSupprimes.map(nomAnimateur))}:noms:.`,
    );
  }
  return lignes.join(' ');
}

function noms(liste: readonly string[]): string {
  const restants = liste.length - NOMS_DETAILLES;
  const detail = liste.slice(0, NOMS_DETAILLES).join(', ');
  return restants > 0
    ? detail + ' ' + $localize`:@@dataSetup.apercu.autres:et ${restants}:count: autre(s)`
    : detail;
}
