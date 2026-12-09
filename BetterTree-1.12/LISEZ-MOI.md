# Better Tree 1.12

## Compiler
GitHub Actions (`.github/workflows/build.yml`) ou `mvn package` -> `target/BetterTree-1.12.jar` (Java 21, Paper 1.21.11).
Supprime l'ancien `config.yml` du plugin avant de relancer.

## Changements 1.12
- **Biomes rares désactivés par défaut** (`rare-biomes.generate: false`) pour tester le reste du plugin sans eux. Le code reste en place : `generate: true` les réactive. La clé a changé de nom, donc une ancienne config avec `enabled: true` ne les réactive pas par accident.
- **Volcan : arbres morts** à la place des arbres en os : tronc noueux tordu qui s'évase en grosses racines, grosses branches tortueuses avec fourches, épines de bois mort vers le haut et vers le bas, débris au pied, racines souterraines. Sans feuilles. Faits de planches brunes (jamais pris pour un arbre par les nettoyages). Les flèches d'os restent.
- **Dépouilles** de créatures dans le volcan : squelette humanoïde (parfois wither), carcasse à quatre pattes, cage thoracique géante avec son crâne.
- **Or ×4** dans les grottes sous le volcan (`volcano.gold-multiplier`, 1 = désactivé).
- **Morceaux d'arbres en l'air** : la suppression des arbres s'arrêtait au-delà d'un certain nombre de blocs par chunk (forêts denses), laissant des feuillages sans tronc. Limite supprimée et chaque bloc d'arbre restant dans la zone est retiré directement.
- **Mur d'eau dans les canyons** : le canyon s'efface progressivement à moins de 12 blocs de l'eau (mer, lac, rivière).
- **Raccords entre chunks** : la taille de la grille des zones est maintenant fixe (`rare-biomes.cell-size: 2176`). La changer (ou changer un rayon au-delà de cell-size / 7.2) déplace toutes les zones et crée des coupures nettes avec les chunks déjà générés.
- **Canyons bien plus grands** : zones de 300 blocs de rayon (2 fois plus larges), plateaux de grès surélevés de 18 à 40 blocs, canyons de 45 à 90 blocs de profondeur, 10 à 40 blocs de large, réseau plus dense avec des mesas isolés. Les cellules de la grille grandissent (`rare-biomes.chance` passe à 0.65 pour garder la même fréquence) : les emplacements des zones changent, donc seulement sur du terrain neuf.
- **Neige qui flotte** : après un biome rare, le nettoyage des feuilles, lianes et plaques de neige sans support est relancé sur le chunk.
- **Feuilles instantanées** : dès qu'un arbre n'a plus aucun tronc (coupé, brûlé, explosé), toutes ses feuilles partent d'un coup (`instant-leaf-decay`, avec ou sans drops).
- **Arbres en os du volcan** : racines souterraines d'os qui plongent dans la roche et se ramifient (en plus des racines visibles en surface).
- **Corail mort** par défaut sur les arbres en os (`dead-coral: true`), dominante *dead brain coral*.
- **Structures d'os bien plus grandes** : arbres de 18 à 54 blocs de haut (troncs épais, racines, grosses branches, couronnes de corail mort) et **flèches d'os pleines** de 36 à 70 blocs, comme des montagnes (pas de caverne).
- **Terrasses vivantes** : herbiers, cornichons de mer, nénuphars, poissons tropicaux, morues et axolotls dans les bassins ; mousse, azalées et petits arbres fleuris sur les bords.
- **Statue dorée** (axolotl ou poisson tropical, or et or brut, yeux noirs) sur un socle de quartz au centre de quelques zones de terrasses (`terraces.statue-chance`).
- **Canyons** : plus d'eau suspendue en l'air (l'eau coupée par le canyon disparaît, l'eau dans les parois devient de la roche).
- **Arbres retirés** : neige posée sur les feuilles et lianes accrochées partent avec l'arbre.
- **Oasis supprimées** (plus de génération). Les montagnes karstiques sont supprimées aussi.
- Biomes rares **jamais superposés** : une seule zone par cellule de grille, le volcan est tiré 5 fois moins souvent (`volcano.weight`).
- Arbres retirés en entier (jamais coupés) dans les zones, et dans une bande autour du volcan. Seul nouvel arbre : l'**arbre en os** (tronc et branches d'os, feuilles en blocs de corail), dans le volcan.
- **/locates <canyon|terrasses|volcan>** : coordonnées et distance de la zone la plus proche.
- **Marais** : chênes remplacés par un arbre tordu avec racines en arcs-boutants, vase au pied et lianes.
- Passage en **Paper 1.21.11 / Java 21** (api-version 1.21).
- **3 biomes rares** (nouveaux chunks seulement, section `rare-biomes` du config) :
  - **Canyons de grès** : parois orange en strates ondulées, couloirs sinueux étroits ou larges, surplombs, sol de sable rouge.
  - **Terrasses calcaires** : colline de roche blanche en gradins avec bassins d'eau turquoise (biome `warm_ocean` pour la couleur de l'eau).
  - **Montagnes volcaniques** : collines de cendres noires, grand volcan à cratère avec lave, fissures de magma, champs de lave solidifiée couverts de mousse grise. Sur la mer, elles forment des îles.
- Une seule grille pour tous les biomes rares : **jamais deux biomes rares l'un sur l'autre**, et aucun mur au bord des zones (plus de filtre par biome vanilla).
- Les arbres touchés par une zone sont retirés en entier (plus d'arbre coupé en deux).
- **/locates <canyon|terrasses|volcan>** : coordonnées du biome rare le plus proche (permission `arbres.locate`, par défaut tout le monde).
- Ces zones remplacent rochers, ruines et décors dans les chunks concernés. `/arbres convert` ne les crée pas.
- Rareté : `rare-biomes.chance` (0.5 par défaut). Pour en voir vite : 1.0.

## Changements 1.11
- Le plugin s'appelle maintenant **Better Tree** (jar `BetterTree-1.11.jar`, dossier `plugins/BetterTree/`). La commande reste `/arbres` (alias `/bettertree` et `/bt`), la permission reste `arbres.admin`.
- Champignons géants (île champignon) : ils ont maintenant des racines en champignon (pied) qui sortent du sol puis s'enfoncent dedans.

## Changements 1.10
- Grands arbres (taïga, troncs 2x2) : les couronnes sont maintenant centrées sur le tronc (elles étaient décalées d'un demi-bloc).
- Palmiers de plage supprimés (`palms` n'existe plus). 
- Moins de rochers (0.10), de rochers de grès (0.12), de ruines (0.02) .

## Changements 1.9
- Palmiers améliorés : tronc courbé qui penche dans 8 directions, léger renflement au pied, couronne dense avec des palmes qui montent puis retombent (longueur adaptée à la hauteur, bouts pendants, une palme parfois manquante), et parfois un palmier jumeau plus court. Valable sur les plages.

## Changements 1.8
- Désert : rochers de grès (`sandstone-rocks`) et ruines de grès (`ruins.desert`).
- Jungle : ruines de pierre moussue avec lianes (`ruins.jungle`).
- Les ruines peuvent cacher un coffre enterré : une dalle sculptée au sol marque l'endroit, il faut creuser de 2 blocs. Butin : or, fer, émeraudes, rarement un diamant, plus des objets propres au biome.

## Changements 1.7
- Arbres bugués (troncs coupés, morceaux flottants) : un arbre n'est remplacé que si le nouvel arbre peut être posé EN ENTIER (dans la zone générée, tronc non bloqué par un autre arbre). Sinon l'arbre d'origine est laissé tel quel. Un arbre d'origine qui touche le bord de la zone traitée est aussi laissé intact.

## Changements 1.6
- End : les arbres d'os sont supprimés (code et config `end.trees` / `end.tree-chance` retirés). Seules les tours d'obsidienne restent (`end.towers`). Le plugin ne modifie aucun biome.

## Changements 1.5
- End : arbres d'os désactivés par défaut (`end.trees: false`).
- Nether : les gros arbres sont de retour (`mushrooms.nether-trees: true`). Un fungus qui touche le bord de la zone traitée est laissé tel quel au lieu d'être coupé ; ombrelles un peu plus petites, sans deuxième étage, pour ne plus fusionner en murs.
