# Poser des exceptions et des verrous

> **En bref**
>
> - Vous interdisez ou rapprochez des personnes, vous gardez ou écartez quelqu'un, et vous verrouillez une partie du plan.
> - Sur quel écran : *Règles du planning*, onglets *Ajustements*, *Verrouillages* et *Consignes*.
> - À avoir fait avant : avoir un plan enregistré pour poser un verrou, qui ne retient que ce que porte ce plan.

Vous interdisez à deux personnes de travailler ensemble, vous gardez quelqu'un sur un créneau ou vous l'écartez d'un jour, et vous verrouillez une partie du plan pour que le prochain calcul n'y touche plus. Les **ajustements manuels**, les **verrouillages** et les **consignes** sont les trois premiers onglets de *Règles du planning* : ce que le prochain calcul doit respecter. Après chaque saisie, relancer le calcul est proposé sur place : une *correction* après une consigne (elle ne rouvre que les places ôtées ou ajoutées), un *calcul complet* repartant du plan après un ajustement ou un verrou.

## Ajustements manuels : interdire ou rapprocher avant le calcul

Un ajustement est une exception ponctuelle, tracée avec sa raison, de trois types : incompatibilité entre deux personnes (jamais le même créneau), paire à privilégier, arrivée groupée (covoiturage, de deux à quatre personnes).

1. Ouvrez *Règles du planning*, onglet *Ajustements*.
2. Commencez la saisie par la personne ; la liste se filtre aussi sur une personne.
3. Indiquez le type, la raison et, si le type le permet, le créneau ou le stand.

**Les contradictions sont refusées à l'enregistrement** : un ajustement qui ne peut pas tenir avec un autre déjà saisi (la même paire à la fois incompatible et en affinité) est refusé avec un message qui nomme les deux, plutôt qu'un planning déclaré infaisable plusieurs minutes plus tard sans rien désigner. Une arrivée groupée validée ([Collecter les disponibilités](collecter-disponibilites.md#traiter-les-demandes-de-covoiturage)) devient un ajustement que seule l'organisation peut annuler, depuis *Animateurs*, onglet *Disponibilités*, puis *Covoiturage* ; cette page ne le modifie ni ne le supprime.

## Comment faire sans affectation forcée

L'affectation forcée et l'indisponibilité forcée n'existent plus depuis la 4.0. Deux gestes les remplacent, et se défont d'un clic :

- **Garder quelqu'un sur un créneau** : placez-le sur le siège depuis la page *Planning* (« Placer », avec « La garder au prochain calcul » cochée) ou verrouillez son siège. Le prochain calcul respecte le verrou, et le reste de sa journée reste libre.
- **Écarter quelqu'un d'un jour** : sur sa fiche, un clic sur le jour, puis « Indisponible ce jour ». La personne n'est plus proposée ce jour-là et ses sièges du jour sont libérés. Le jour est toujours entier : la fiche ne connaît pas le créneau. Pour une indisponibilité sur une plage de la journée, retirez la personne du siège et verrouillez-la ailleurs.

## Verrouillages : geler une partie du plan

Un verrou garde une personne sur un créneau, un stand sur une journée, ou une journée entière : le prochain calcul n'y touche plus et optimise le reste. Il conserve ce qu'un calcul a produit, sans rien dire de ce qui devrait s'y trouver, et ne retient que ce que porte le plan enregistré : après une réinitialisation ou un import, posez-le de nouveau. Pour verrouiller tout le planning d'une personne, le bouton de sa fiche pose un verrou par créneau.

1. Ouvrez *Règles du planning*, onglet *Verrouillages* (ou verrouillez depuis la fiche d'une personne, le panneau d'un siège, ou la section *Fragilité* de l'onglet *Risques* du Diagnostic).
2. Avant de poser un verrou, l'écran compte les affectations qu'il figera et mène à la journée qui les montre.
3. Confirmez.

Ajustements et verrouillages se cochent à plusieurs (« Tout sélectionner » suit le filtre) et se suppriment ou se déverrouillent d'un geste, après une seule confirmation ; le compte rendu dit ce qui est passé et ce qui a été refusé. Le troisième onglet, *Consignes*, porte les fermetures imposées de l'extérieur : [Appliquer une consigne de l'autorité](appliquer-une-consigne.md).
