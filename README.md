# NightGuard AntiCheat

![Build](https://img.shields.io/github/actions/workflow/status/CHANGE-ME/NightGuard/build.yml?branch=main)
![Minecraft](https://img.shields.io/badge/Minecraft-1.21.11-brightgreen)
![Paper](https://img.shields.io/badge/Paper-1.21.11-blue)
![Java](https://img.shields.io/badge/Java-21-orange)
![License](https://img.shields.io/badge/License-MIT-yellow)

🇫🇷 [Français](#français) · 🇬🇧 [English](#english)

> Remplacez `CHANGE-ME` par votre nom d'utilisateur GitHub dans ce fichier et dans `plugin.yml`.

---

## Français

NightGuard est un anti-cheat modulaire et open source pour **Paper 1.21.11**. Sa priorité : la **fiabilité** et la **réduction des faux positifs**. Il privilégie la prévention (Anti-Xray natif de Paper) et utilise un système de violations progressives plutôt que des sanctions sur une seule anomalie.

### Fonctionnalités (version 1.0)

| Module | Description |
|---|---|
| **Fly** | Compare le déplacement vertical à la trajectoire vanilla (gravité/frottement) : vol, vol stationnaire, chute ralentie, saut trop haut. |
| **Speed** | Vitesse horizontale maximale, avec effets de potion, glace, soul speed, ping et TPS. |
| **ModDetection** | Détecte à la connexion les mods interdits qui ouvrent un canal vers le serveur (minimaps Xaero/VoxelMap/JourneyMap…) ou une marque de client connue ; kick configurable ; `/ng mods` cliquable pour interdire/autoriser ; OP exemptés. Liste dans `mods.yml`. |
| **XrayProtection** | Vérifie (lecture seule) que l'Anti-Xray natif de Paper est actif et masque les minerais attendus ; prévient le staff sinon. |
| **ViolationManager** | VL par joueur et par check, décroissance, niveaux LOW/MEDIUM/HIGH, kick configurable, ban très encadré. |
| **Stockage** | SQLite asynchrone (historique par joueur, événements de connexion, aucune IP). |
| **Administration** | Commandes `/ng`, alertes réservées au staff, exemptions, mode test, mode alerte seule. |

Exemptions gérées par Fly/Speed : créatif/spectateur, vol autorisé, élytres, riptide/trident, véhicules, knockback et dégâts, explosions et charges de vent, pistons, slime/lits (rebonds), miel, toiles, neige poudreuse, échelles/lianes, eau/lave, colonnes de bulles, bateaux/shulkers, téléportations, changements de monde, respawn, effets de potion (Vitesse, Saut, Lévitation, Chute lente).

### Feuille de route

- **1.1** Freecam, FastBreak, Reach, KillAura, AutoClicker
- **1.2** Analyse de comportements, statistiques de minage, ESPProtection, RadarProtection
- **2.0** Tableau de bord, stockage MySQL, système de mises à jour

### Installation

1. Téléchargez le JAR dans les *Releases* (ou compilez-le, voir plus bas).
2. Placez-le dans `plugins/` d'un serveur **Paper 1.21.11** (Java 21).
3. Démarrez le serveur, puis éditez `plugins/NightGuard/config.yml`.
4. **Le mode test est actif par défaut** : aucune sanction n'est appliquée, les alertes indiquent ce qui *aurait* été fait. Observez votre serveur quelques jours, puis passez `punishments.test-mode: false`.

### Commandes

| Commande | Permission | Description |
|---|---|---|
| `/ng help` | `nightguard.admin` | Aide |
| `/ng reload` | `nightguard.reload` | Recharge config et traductions |
| `/ng alerts` | `nightguard.alerts` | Active/désactive vos alertes |
| `/ng notifications` | `nightguard.alerts` | Active/désactive vos notifications système |
| `/ng info <joueur>` | `nightguard.violations` | Informations sur un joueur |
| `/ng violations <joueur>` | `nightguard.violations` | Violations en cours |
| `/ng history <joueur>` | `nightguard.violations` | Historique des détections |
| `/ng reset <joueur>` | `nightguard.violations` | Réinitialise violations et historique |
| `/ng debug <joueur>` | `nightguard.debug` | Métriques de mouvement (barre d'action) |
| `/ng bypass <joueur>` | `nightguard.admin` | Exemption temporaire |
| `/ng checks` | `nightguard.admin` | État des checks et de l'Anti-Xray |
| `/ng stats` | `nightguard.admin` | Statistiques de la session |
| `/ng mods` | `nightguard.admin` | Mods interdits/autorisés : cliquez sur un mod pour changer son statut |

Permissions : `nightguard.admin` (inclut alerts, debug, reload, violations), `nightguard.alerts`, `nightguard.bypass` (exemption totale, non incluse dans admin), `nightguard.debug`, `nightguard.reload`, `nightguard.violations`.

### Configuration

Tout est dans `config.yml` (commenté) : modules, seuils de violations, modes de sanction, périodes de grâce, tolérances de mouvement, Anti-Xray, stockage. Les valeurs sont validées au démarrage : une valeur invalide est remplacée par sa valeur par défaut avec un avertissement en console. Les traductions sont dans `languages/fr.yml` et `languages/en.yml`.

Niveaux : **LOW** (< `warning-threshold`) journalisation seule · **MEDIUM** alerte au staff · **HIGH** (≥ `kick-threshold`) kick automatique si activé. Un ban n'est possible que si `automatic-ban: true`, après au moins un kick, `min-flags-for-ban` détections et `ban-threshold` points cumulés : jamais sur une détection isolée.

### Limitations techniques (à lire)

- **ModDetection** ne voit que les mods qui communiquent avec le serveur. Freecam, ESP et la plupart des Xray en mod client n'utilisent aucun canal : ils ne sont **pas** détectables par la liste de mods. Un client modifié peut aussi falsifier sa marque et ses canaux.
- Un plugin serveur **ne peut pas détecter** de façon fiable un ESP, une Freecam ou une minimap qui ne modifient que l'affichage. NightGuard ne le prétend pas : prévention (Anti-Xray de Paper) et contrôles comportementaux uniquement, dans les versions à venir.
- Les informations envoyées par le client (marque, canaux) ne sont jamais une preuve ; elles ne servent qu'à des indices (ModDetection, version 1.2).
- **Fly/Speed** : un cheat qui reproduit exactement la physique vanilla, ou un speed inférieur à `max-horizontal`, n'est pas détecté. Le « timer » n'est pas couvert. Des plugins qui déplacent les joueurs sans téléportation peuvent causer des détections isolées : utilisez le mode test et `/ng bypass`.
- L'Anti-Xray de Paper est lu depuis `config/paper-world-defaults.yml` et `paper-world.yml` ; NightGuard ne les modifie jamais. Voir [docs/ANTIXRAY.md](docs/ANTIXRAY.md).
- Les VL ne sont pas conservés après un redémarrage du serveur (l'historique, lui, est en base).

### Compilation

```bash
gradle wrapper --gradle-version 8.14.3   # une seule fois, puis commitez gradle/ et gradlew
./gradlew build                          # JAR dans build/libs/
```

Prérequis : JDK 21. L'API utilisée est `io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT`.

### Contribution et licence

Voir [CONTRIBUTING.md](CONTRIBUTING.md). Licence [MIT](LICENSE).

---

## English

NightGuard is a modular open-source anti-cheat for **Paper 1.21.11**. Its priorities are **reliability** and **minimising false positives**. It favours prevention (Paper's native Anti-Xray) and uses progressive violation levels instead of punishing a single anomaly.

### Features (version 1.0)

- **Fly**: compares vertical movement to vanilla physics (flight, hovering, slowed falling, over-high jumps).
- **Speed**: horizontal speed limit aware of potion effects, ice, soul speed, ping and TPS.
- **XrayProtection**: read-only check that Paper's native Anti-Xray is enabled and hides the expected ores; warns staff otherwise.
- **ViolationManager**: per-player per-check VL, decay, LOW/MEDIUM/HIGH levels, configurable kick, heavily restricted ban.
- **Storage**: async SQLite (per-player history, join/quit events, no IP addresses).
- **Administration**: `/ng` commands, staff-only alerts, exemptions, test mode, alert-only mode.

### Installation

1. Download the JAR from *Releases* (or build it, see below).
2. Drop it into `plugins/` on a **Paper 1.21.11** server (Java 21).
3. Start the server and edit `plugins/NightGuard/config.yml`.
4. **Test mode is enabled by default**: no sanction is applied; alerts tell you what *would* have happened. Observe your server for a few days, then set `punishments.test-mode: false`.

### Commands & permissions

See the French table above (identical). Set `general.language: en` for English messages.

### Limitations

A server-side plugin **cannot reliably detect** ESP, Freecam or minimaps that only alter rendering. NightGuard does not claim to. Client-reported information is never treated as proof. Fly/Speed cannot catch cheats that reproduce vanilla physics exactly, and "timer" cheats are not covered yet. Violation levels are not kept across server restarts (history is stored in the database).

### Building

```bash
gradle wrapper --gradle-version 8.14.3   # once, then commit gradle/ and gradlew
./gradlew build                          # JAR in build/libs/
```

### Contributing & license

See [CONTRIBUTING.md](CONTRIBUTING.md). Licensed under the [MIT License](LICENSE).
