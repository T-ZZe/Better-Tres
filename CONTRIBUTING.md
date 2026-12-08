# Contribuer à NightGuard / Contributing

## Règles du projet
1. **Aucune détection fictive.** Ne pas annoncer ce que l'API Paper ne permet pas d'observer. Documenter les limites de chaque check (Javadoc de la classe).
2. **Faux positifs d'abord.** Tout nouveau check doit avoir : buffer, tolérance ping/TPS, exemptions pour les mécaniques vanilla, et des tests de trajectoires *légitimes*.
3. **Jamais de sanction sur une seule détection.** Passer par `ViolationManager`.
4. **Threads.** Les appels Bukkit restent sur le thread principal ; les E/S disque passent par `Storage` (asynchrone).
5. **Pas de TODO ni de méthode vide** pour une fonctionnalité annoncée.
6. La logique pure (règles, calculs) va dans des classes sans dépendance Bukkit, pour être testable.

## Workflow
```bash
./gradlew build   # compile + tests
```
Ouvrez une issue avant un gros changement, une PR par fonctionnalité, mettez à jour `CHANGELOG.md`, `config.yml` commenté et les deux fichiers de langue (fr/en).
