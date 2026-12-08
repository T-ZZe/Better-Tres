# Changelog

## [1.0.0]
### Ajouté
- Socle : configuration validée, traductions FR/EN (MiniMessage), modules activables.
- `ViolationManager` : VL par check, décroissance, niveaux LOW/MEDIUM/HIGH, mode test, mode alerte seule, ban très encadré.
- Checks `Fly` et `Speed` avec exemptions vanilla, tolérance ping/TPS et périodes de grâce.
- `XrayProtection` : inspection en lecture seule de l'Anti-Xray natif de Paper, avertissements au staff.
- Stockage SQLite asynchrone, historique par joueur plafonné, événements de connexion (sans IP).
- Commandes `/ng` (help, reload, alerts, notifications, info, violations, history, reset, debug, bypass, checks, stats) et permissions.
- `ModDetection` : détection de mods interdits par canaux de plugin et marque du client, `mods.yml`, commande cliquable `/ng mods`, exemption des OP.
- Anti-Xray : message regroupé et option `xray.ignored-worlds`.
- Tests unitaires (violations, règles de mouvement dont trajectoires légitimes, configuration, stockage) et GitHub Actions.
