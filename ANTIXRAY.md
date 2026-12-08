# Configuration de l'Anti-Xray de Paper

NightGuard **ne modifie jamais** les fichiers de Paper : il les lit pour vous prévenir si la protection est absente ou incomplète (`/ng checks`).

L'Anti-Xray se configure dans `config/paper-world-defaults.yml` (tous les mondes) ou dans `<monde>/paper-world.yml` (un monde), section `anti-xray`. Les clés ci-dessous sont celles de la documentation PaperMC ; **vérifiez-les contre le fichier généré par votre version 1.21.11** et la documentation officielle (docs.papermc.io, « Anti-Xray »), car Paper peut les faire évoluer.

```yaml
anti-xray:
  enabled: true
  engine-mode: 2            # 1 = masque tous les minerais ; 2 = ajoute de faux minerais
  max-block-height: 64
  update-radius: 2
  lava-obscures: false
  use-permission: false
  hidden-blocks:            # utilisé par engine-mode 2 et 3
    - diamond_ore
    - deepslate_diamond_ore
    - ancient_debris
    - gold_ore
    - deepslate_gold_ore
    - iron_ore
    - deepslate_iron_ore
    - emerald_ore
    - deepslate_emerald_ore
    - redstone_ore
    - deepslate_redstone_ore
    - lapis_ore
    - deepslate_lapis_ore
    - copper_ore
    - deepslate_copper_ore
```

Pour le Nether (`ancient_debris`), configurez le monde `world_nether` avec son propre `paper-world.yml` ou ajoutez les blocs aux valeurs par défaut. Après modification, redémarrez le serveur, puis faites `/ng checks`.

Limites : l'Anti-Xray n'est pas une protection absolue (un client peut déduire des informations d'autres sources). Il réduit fortement l'intérêt des Xray classiques ; l'analyse statistique du minage est prévue en version 1.2.
