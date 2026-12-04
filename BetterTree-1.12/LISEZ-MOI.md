# Better Tree 1.12

## Compiler
GitHub Actions (`.github/workflows/build.yml`) ou `mvn package` -> `target/BetterTree-1.12.jar` (Java 21, Paper 1.21.11).
Supprime l'ancien `config.yml` du plugin avant de relancer.

## Changements 1.12
- Passage en **Paper 1.21.11 / Java 21** (api-version 1.21).
- **4 biomes rares** (nouveaux chunks seulement, section `rare-biomes` du config) :
  - **Canyons de grès** : parois orange en strates ondulées, couloirs sinueux étroits ou larges, surplombs, sol de sable rouge.
  - **Terrasses calcaires** : colline de roche blanche en gradins avec bassins d'eau turquoise (biome `warm_ocean` pour la couleur de l'eau).
  - **Montagnes volcaniques** : collines de cendres noires, grand volcan à cratère avec lave, fissures de magma, champs de lave solidifiée couverts de mousse grise.
  - **Montagnes karstiques** : immenses piliers rocheux (40 à 100 blocs) couverts de mousse, de feuillage et de petits arbres, vallée de forêt humide.
- Ces zones remplacent rochers, oasis, ruines et décors dans les chunks concernés. `/arbres convert` ne les crée pas.
- Rareté réglable : `chance`, `radius`, `cell-size`. Pour en voir vite : chance 1.0.

## Changements 1.11
- Le plugin s'appelle maintenant **Better Tree** (jar `BetterTree-1.11.jar`, dossier `plugins/BetterTree/`). La commande reste `/arbres` (alias `/bettertree` et `/bt`), la permission reste `arbres.admin`.
- Champignons géants (île champignon) : ils ont maintenant des racines en champignon (pied) qui sortent du sol puis s'enfoncent dedans.

## Changements 1.10
- Grands arbres (taïga, troncs 2x2) : les couronnes sont maintenant centrées sur le tronc (elles étaient décalées d'un demi-bloc).
- Palmiers de plage supprimés (`palms` n'existe plus). Les palmiers restent dans les oasis.
- Moins de rochers (0.10), de rochers de grès (0.12), de ruines (0.02) et d'oasis (0.015).

## Changements 1.9
- Palmiers améliorés : tronc courbé qui penche dans 8 directions, léger renflement au pied, couronne dense avec des palmes qui montent puis retombent (longueur adaptée à la hauteur, bouts pendants, une palme parfois manquante), et parfois un palmier jumeau plus court. Valable sur les plages et dans les oasis.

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
