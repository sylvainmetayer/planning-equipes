import { EtatAutorisation, TypeAutorisation } from './models';

// The words of the two tracked authorisations of a minor under 16 (L4153-3, D4153-5), said once for the
// animateur's form and the compliance report. `$localize` runs from a function, never at import time.

export const TYPES_AUTORISATION: TypeAutorisation[] = ['INSPECTION_TRAVAIL', 'REPRESENTANT_LEGAL'];
export const ETATS_AUTORISATION: EtatAutorisation[] = [
  'A_DEMANDER',
  'DEMANDEE',
  'RECUE',
  'SANS_OBJET',
];

export function libelleTypeAutorisation(type: TypeAutorisation): string {
  return type === 'INSPECTION_TRAVAIL'
    ? $localize`:@@autorisation.type.inspection:Autorisation de l'inspection du travail`
    : $localize`:@@autorisation.type.representant:Accord écrit du représentant légal`;
}

export function libelleEtatAutorisation(etat: EtatAutorisation): string {
  switch (etat) {
    case 'A_DEMANDER':
      return $localize`:@@autorisation.etat.aDemander:À demander`;
    case 'DEMANDEE':
      return $localize`:@@autorisation.etat.demandee:Demandée`;
    case 'RECUE':
      return $localize`:@@autorisation.etat.recue:Reçue`;
    default:
      return $localize`:@@autorisation.etat.sansObjet:Sans objet`;
  }
}
