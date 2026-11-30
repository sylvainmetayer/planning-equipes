import { ApiError } from '../../core/api.service';
import { errorMessage } from '../../core/error-message';

/**
 * A refusal of the access code, in the reader's language: the server sends a
 * stable `code` (`EspaceAccesService`), this screen words it. Anything else —
 * a network failure, a code this build does not know — keeps its message.
 */
export function codeRefusal(error: unknown): string {
  switch (error instanceof ApiError ? error.code : null) {
    case 'ESPACE_SANS_EMAIL':
      return $localize`:@@espace.code.refus.sansEmail:Aucune adresse e-mail n'est enregistrée pour vous : prévenez la personne qui vous a transmis ce lien.`;
    case 'ESPACE_CODE_MANQUANT':
      return $localize`:@@espace.code.refus.manquant:Saisissez le code reçu par e-mail.`;
    case 'ESPACE_CODE_INCORRECT':
      return $localize`:@@espace.code.refus.incorrect:Code incorrect : vérifiez les six chiffres reçus.`;
    case 'ESPACE_CODE_EXPIRE':
      return $localize`:@@espace.code.refus.expire:Code expiré ou trop d'essais : demandez un nouveau code.`;
    case 'ESPACE_TROP_DE_CODES':
      return $localize`:@@espace.code.refus.tropDeCodes:Trop de codes demandés sans en utiliser aucun : réessayez dans quelques minutes.`;
    case 'ESPACE_ENVOI_ECHOUE':
      return $localize`:@@espace.code.refus.envoiEchoue:L'envoi du code a échoué : réessayez dans quelques instants.`;
    default:
      return errorMessage(error);
  }
}
