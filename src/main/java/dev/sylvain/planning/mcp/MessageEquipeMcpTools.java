package dev.sylvain.planning.mcp;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.message.MessageEquipeService;
import dev.sylvain.planning.service.message.MessageEquipeService.Apercu;
import dev.sylvain.planning.service.message.MessageEquipeService.DemandeMessage;
import dev.sylvain.planning.service.message.MessageEquipeService.Personne;
import dev.sylvain.planning.service.message.MessageEquipeService.RapportMessage;
import dev.sylvain.planning.service.message.MessageEquipeService.Scope;
import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;

/**
 * MCP tools over the organisation's messages to the team
 * ({@code MessageEquipeResource}): the count a scope reaches, and the send.
 *
 * <p>One verb of its own (ADR 0127): sending a free text by mail to many people
 * is never a mode of another tool, and it declares {@code openWorldHint = true}
 * like the others that write to people. The text is the caller's and travels to
 * the service as typed; it is not echoed back, not journalled and not kept.</p>
 *
 * <p>People come back as ids and counts: a name is the screen's, never this
 * transport's.</p>
 */
@EditionCiblee
@RefusMetier
@Journalise
@ApplicationScoped
public class MessageEquipeMcpTools {

    private final MessageEquipeService messages;

    @Inject
    MessageEquipeMcpTools(MessageEquipeService messages) {
        this.messages = messages;
    }

    /** How many people a scope reaches, by id. */
    public record ApercuMessageView(int nombre, int sansEmail, List<String> animateurIds) {}

    /** How a send went, by id. */
    public record RapportMessageView(
            long envoi, int destinataires, int envoyes, int sansEmail, List<String> echecIds) {}

    @Computes
    @Tool(
            name = "previsualiser_message_equipe",
            description = "Liste les personnes qu'un périmètre atteindrait, sans rien envoyer : le nombre à "
                    + "confirmer à envoyer_message_equipe, les animateurs par id et combien n'ont pas d'adresse. "
                    + "Périmètres : TOUS ; JOUR (valeur = un jour AAAA-MM-JJ, ceux qui ont un siège ce jour-là dans le "
                    + "plan publié) ; STAND (valeur = id du stand) ; SILENCIEUX (ceux qui ont un siège et n'ont pas "
                    + "confirmé) ; CATEGORIE (valeur = id de la catégorie de jeu, ceux qui la pratiquent).",
            annotations =
                    @Tool.Annotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    ApercuMessageView previewTeamMessage(
            @ToolArg(description = "TOUS, JOUR, STAND, SILENCIEUX ou CATEGORIE") String perimetre,
            @ToolArg(
                            description =
                                    "Le jour, le stand ou la catégorie du périmètre ; omis pour TOUS et SILENCIEUX",
                            required = false)
                    String valeur,
            @ToolArg(description = EditionArg.DESCRIPTION) @EditionArg String edition) {
        Apercu apercu = messages.preview(scope(perimetre), valeur);
        return new ApercuMessageView(
                apercu.nombre(),
                apercu.sansEmail(),
                apercu.destinataires().stream().map(Personne::animateurId).toList());
    }

    @Tool(
            name = "envoyer_message_equipe",
            description = "Écrit un message libre de l'organisation à une partie de l'équipe : ENVOIE UN COURRIEL à "
                    + "chaque personne du périmètre, le texte tel que vous l'écrivez (texte brut, rien n'est analysé : "
                    + "ne pas y mettre d'information sur un mineur). Appeler previsualiser_message_equipe d'abord et "
                    + "passer son nombre en nombreAttendu : si la sélection a changé entre-temps, l'envoi est refusé. "
                    + "Refusé hors de l'édition active, à 0 destinataire, au-delà du plafond d'un envoi ou de l'heure. "
                    + "afficherJusquau (AAAA-MM-JJ) garde le message en tête de l'espace de chacun jusqu'à cette date ; "
                    + "omis, il n'y est pas affiché. Le compte rendu donne les nombres et les échecs par id.",
            annotations =
                    @Tool.Annotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = false,
                            openWorldHint = true))
    RapportMessageView sendTeamMessage(
            @ToolArg(description = "TOUS, JOUR, STAND, SILENCIEUX ou CATEGORIE") String perimetre,
            @ToolArg(
                            description =
                                    "Le jour, le stand ou la catégorie du périmètre ; omis pour TOUS et SILENCIEUX",
                            required = false)
                    String valeur,
            @ToolArg(description = "Le sujet du courriel, sur une ligne") String objet,
            @ToolArg(description = "Le texte, des paragraphes séparés par une ligne vide") String texte,
            @ToolArg(description = "Le nombre de personnes annoncé par previsualiser_message_equipe") int nombreAttendu,
            @ToolArg(
                            description = "Dernier jour d'affichage dans l'espace, AAAA-MM-JJ ; omis, pas d'affichage",
                            required = false)
                    String afficherJusquau,
            @ToolArg(
                            description = "Clé de cet envoi : la même clé ne part qu'une fois ; omise, tirée au hasard",
                            required = false)
                    String cle,
            @ToolArg(description = EditionArg.DESCRIPTION) @EditionArg String edition) {
        RapportMessage compte = messages.send(new DemandeMessage(
                cle == null || cle.isBlank() ? UUID.randomUUID().toString() : cle,
                scope(perimetre),
                valeur,
                objet,
                texte,
                nombreAttendu,
                day(afficherJusquau)));
        return new RapportMessageView(
                compte.id(),
                compte.destinataires(),
                compte.envoyes(),
                compte.sansEmail().size(),
                compte.echecs().stream().map(Personne::animateurId).toList());
    }

    private static Scope scope(String perimetre) {
        try {
            return Scope.valueOf(perimetre == null ? "" : perimetre.strip().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BusinessError.Invalid("Périmètre inconnu : TOUS, JOUR, STAND, SILENCIEUX ou CATEGORIE attendu.");
        }
    }

    private static LocalDate day(String jour) {
        if (jour == null || jour.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(jour.strip());
        } catch (DateTimeParseException e) {
            throw new BusinessError.Invalid("La date d'affichage s'écrit AAAA-MM-JJ.");
        }
    }
}
