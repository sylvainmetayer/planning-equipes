package dev.sylvain.planning.service.push;

import java.util.Set;

/**
 * What a push notification announces, and the words it says it with.
 *
 * <p>Three facts, the same as the mail's: a publication that moved this
 * person's shifts, the reminder of the day before, the organisation's answer
 * to an absence the person reported. The wording is written here and nowhere
 * else, and holds <b>no name, no date, no stand, nothing about a minor</b>: it
 * says that something is waiting and the link takes the person to their espace,
 * which is where the detail lives. A push service sees the fact of a
 * notification; this keeps the fact all it could learn from the text too, were
 * the encryption ever broken.</p>
 */
public enum PushKind {
    PUBLICATION("Votre planning a changé", "Ouvrez votre espace pour lire ce qui a bougé."),
    RAPPEL_VEILLE("Vous avez un poste demain", "Ouvrez votre espace pour voir où et quand."),
    REPONSE_SIGNALEMENT(
            "L'organisation a répondu à votre signalement", "Ouvrez votre espace pour voir où cela en est."),
    /** Several facts inside one minute, told once. */
    REGROUPEMENT("Du nouveau dans votre espace", "Plusieurs informations vous attendent.");

    private final String title;

    private final String body;

    PushKind(String title, String body) {
        this.title = title;
        this.body = body;
    }

    public String title() {
        return title;
    }

    public String body() {
        return body;
    }

    /** The one kind that says what {@code kinds} announce: itself when alone, the grouped one otherwise. */
    static PushKind of(Set<PushKind> kinds) {
        return kinds.size() == 1 ? kinds.iterator().next() : REGROUPEMENT;
    }
}
