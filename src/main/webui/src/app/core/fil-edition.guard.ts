import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { isEmptyEdition } from '../pages/accueil/accueil';
import { buildEtapesDefs } from '../shell/etapes';
import { FilEditionStore } from './fil-edition.store';

/**
 * The application opens on the step in progress: `/` leads to the landing of
 * the step the edition's state names. An edition with nothing entered, or a
 * state that cannot be read, keeps the former home — its « Démarrer » block is
 * the way in, and the error sentence is the way out.
 */
export const etapeEnCoursGuard: CanActivateFn = async () => {
  const fil = inject(FilEditionStore);
  const router = inject(Router);
  await fil.ready();
  const etat = fil.etat();
  const etape = fil.etapeEnCours();
  if (!etat || !etape || isEmptyEdition(etat)) {
    return true;
  }
  const landing = buildEtapesDefs().find((def) => def.id === etape)?.onglets[0];
  return landing
    ? router.createUrlTree([landing.route], { queryParams: landing.queryParams })
    : true;
};
