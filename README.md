<div align="center">

<img src="assets/logo.png" alt="SkyHand" width="140">

# SHCargaison

*La Cargaison : des caisses qui tombent du ciel en parachute dans l'arène, à ouvrir avant les autres.*

<img src="https://img.shields.io/badge/Paper-26.3-f2a900?style=for-the-badge" alt="Paper 26.3"> <img src="https://img.shields.io/badge/Java-25-e76f00?style=for-the-badge" alt="Java 25"> <img src="https://img.shields.io/badge/SkyHand-Opale-3aa655?style=for-the-badge" alt="SkyHand Opale">

</div>

---

## Présentation

L'évènement de l'arène d'Opale, qui remplace CrazyEnvoys. Tout est affiché par paquets aux seuls joueurs proches : aucun
bloc posé, aucune entité dans le monde, aucun chunk chargé, rien ne reste dans l'arène après un arrêt.

- **Vagues et largages** : une Cargaison compte une ou plusieurs vagues (`types.<type>.vagues`, la Double Cargaison en a
  deux). Le nombre de caisses d'une vague suit les joueurs de l'arène (`caisses-par-joueur-min/max`, 10 à 12 sur Opale,
  entre `caisses-min` et `caisses-max`) : un joueur qui arrive en cours de vague en ajoute. Elles tombent en largages
  rapprochés (`entre-largages`), plutôt près des joueurs, le premier plus gros ; dès que tout ce qui est tombé est
  ouvert, le suivant arrive en quelques secondes (`relance`). La vague finit à `duree`, ou plus tôt quand tout est tombé
  et ouvert.
- **Caisses rares** : `caisses.rare.part` % des caisses de chaque vague (10 % sur Opale), plus grandes, avec un contour
  violet et un faisceau visibles de loin. Elles s'ouvrent en gardant le clic droit dessus `ouverture` (3 s) : la barre
  avance au milieu de l'écran et sur l'étiquette, vue de tous. Lâcher le clic, un coup d'un autre joueur, la mort ou un
  pas de trop coupent l'ouverture (le joueur voit pourquoi), et la caisse reste à prendre. Les joueurs Bedrock l'ouvrent
  sans garder le clic, en restant près d'elle.
- **Délai entre deux caisses** : il s'affiche en barre d'action après chaque caisse ; un clic trop tôt affiche ce qui
  reste au milieu de l'écran, et en gardant le clic la caisse s'ouvre dès que c'est possible.
- **Révélation** : après le dernier largage, quand il ne reste que `revelation` caisses, elles s'illuminent : faisceau,
  contour doré vu à travers les murs, et elles se voient de plus loin (`distance-revelation`).
- **Fin** : le podium à tout le serveur, une ligne à chaque joueur qui a ouvert une caisse (combien, quelle place), la
  récompense du meilleur collecteur (`meilleur-collecteur`) et les commandes de `resultats` pour les 3 premiers (sur
  Opale, le podium part sur Discord par SHDiscord).
- **Lots** : chaque caisse tire `lots-par-caisse` lots différents, au poids : un lot de poids 20 sort deux fois plus
  qu'un lot de poids 10, où qu'il soit dans la liste. `/shcargaison lots` donne la vraie chance de chaque lot d'être
  dans une caisse. Un lot peut avoir des dates (`du`, `au`), et se remplacer par un autre pour qui a déjà une permission
  (`sauf-permission`, `sinon`).
- **Fusée et statue du lanceur** : une fusée de Cargaison (`/shcargaison flare`) lance la sienne, d'un clic droit. Tout
  le monde sait qui l'a lancée : sa statue géante, à sa peau, danse au milieu de l'arène avec la fusée en main
  (`/shcargaison statue` la place), son visage est sur les parachutes de ses caisses, et leur nom dit « Caisse de … ».
- **Statistiques** : caisses ouvertes, caisses rares, record, victoires, participations (`joueurs.yml`), pour les
  placeholders et un classement ajLeaderboards. À la fin d'une Cargaison, chaque joueur qui a ouvert une caisse lit sous sa
  ligne « vous finissez 3e » une seule ligne sur son record : « Nouveau record ! 14 caisses, contre 11 avant. », « Votre
  record est 12 caisses. », ou « Votre record démarre à 9 caisses. » quand il n'en avait pas (textes `fin.record-nouveau`,
  `fin.record-actuel`, `fin.record-premier` de `messages.yml`).

Le calendrier du bot Discord lance les Cargaisons d'Opale (`shcargaison start`, `shcargaison start double`) ; le plugin
n'a pas d'horloge à lui.

## Commandes et permissions

| Commande | Permission | Rôle |
|---|---|---|
| `/cargaison` (`/carg`, `/envoy`, `/envoys`) | `shcargaison.use` (tous) | La Cargaison en cours ou la prochaine, et ses statistiques. |
| `/shcargaison start [type]` | `shcargaison.admin.start` | Lance une Cargaison ; s'il y en a une, celle-ci part juste après. |
| `/shcargaison stop` | `shcargaison.admin.stop` | Arrête la Cargaison en cours, sans podium. |
| `/shcargaison edit` | `shcargaison.admin.edit` | Éditeur des emplacements : clic droit sur un bloc = un emplacement, clic gauche sur une marque = retiré. |
| `/shcargaison lots [caisse]` | `shcargaison.admin.lots` | La vraie chance de chaque lot. |
| `/shcargaison flare <joueur> [fusee] [nombre]` | `shcargaison.admin.flare` | Donne des fusées de Cargaison. |
| `/shcargaison statue` | `shcargaison.admin.statue` | Place la statue du lanceur là où on est, tournée comme on regarde. |
| `/shcargaison info` | `shcargaison.admin.info` | État, temps pris par tick, paquets envoyés, erreurs. |
| `/shcargaison reload` | `shcargaison.admin.reload` | Relit config.yml, messages.yml et emplacements.yml. |

`/crazyenvoys` marche aussi pour `/shcargaison`. `shcargaison.fusee` (tous) permet d'utiliser une fusée,
`shcargaison.bypass` d'ouvrir sans délai et en créatif, `shcargaison.admin` donne toutes les sous-commandes.

## Placeholders

| Placeholder | Valeur |
|---|---|
| `%shcargaison_actif%` | `oui` pendant une Cargaison (pause entre deux vagues comprise), `non` sinon |
| `%shcargaison_barre%` | Texte de la barre du haut (`barre` de messages.yml), avec les caisses du joueur |
| `%shcargaison_progression%` | Caisses restantes de la vague, de 100 à 0 |
| `%shcargaison_nom%`, `%shcargaison_vague%`, `%shcargaison_vagues%` | Type en cours, vague, nombre de vagues |
| `%shcargaison_restantes%`, `%shcargaison_temps%` | Caisses pas encore ouvertes, temps restant |
| `%shcargaison_lanceur%` | Joueur qui l'a lancée, vide si c'est le serveur |
| `%shcargaison_joueur_caisses%` | Caisses ouvertes par le joueur pendant la Cargaison en cours |
| `%shcargaison_top_1%` à `_3%` | Podium en direct |
| `%shcargaison_total%`, `_rares%`, `_meilleure%`, `_victoires%`, `_participations%` | Statistiques du joueur |

## Fichiers

- `config.yml` : types de Cargaison, sortes de caisses et leurs lots, chute et parachute, ouverture, faisceaux,
  affichage, statue, fusées, sons, particules, éditeur. Chaque réglage est expliqué dans le fichier.
- `messages.yml` : tous les textes, avec `[/commande]` cliquable et les placeholders de PlaceholderAPI.
- `emplacements.yml` : les emplacements des caisses et de la statue, écrit par l'éditeur.
- `joueurs.yml` : les statistiques, écrit par le plugin hors du fil principal.

Au premier démarrage, le plugin reprend les emplacements de CrazyEnvoys (`plugins/CrazyEnvoys/users.yml`), le compteur
`cargaison` de SHDataPlaceholders (divisé par 4, CrazyEnvoys comptait un par lot) et lance les commandes de
`premier-demarrage` (sur Opale, la création du classement ajLeaderboards).

Le journal passe par SHLogs (dossier SHCargaison) : `caisses` (chaque caisse ouverte et ses lots), `vagues`, `fusees`,
`admin`.

## Affichage et performances

Les caisses sont des block displays et des item displays en têtes peintes, avec une Interaction pour le clic, créés par
`World#createEntity` sans jamais être ajoutés au monde : le serveur prépare leurs données une fois par sorte de caisse,
chaque caisse ne change que son id et sa position. La chute est un seul téléport interpolé par le client. Un joueur ne
reçoit que ce qui est près de lui, une fois son chunk envoyé, et tout lui est retiré quand il change de monde, meurt, se
déconnecte, ou à la fin. La statue est un Mannequin, avec sa danse en petits paquets communs à tous.

Mesuré avec 40 bots dans l'arène pendant une vague de 120 caisses : 1,1 µs par joueur et par tick, soit environ 0,2 ms
par tick à 200 joueurs, et 3,2 paquets par joueur et par seconde.

## Compilation

```
mvn package
```

Java 25, Paper 26.3. Le jar est dans `target/`.
