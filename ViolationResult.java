package fr.nightguard.violations;

/**
 * Résultat d'un signalement.
 *
 * @param check      nom du check
 * @param vl         niveau de violation après ajout
 * @param severity   gravité calculée
 * @param action     sanction effectivement à appliquer (NONE en mode test / alerte)
 * @param wouldBe    sanction qui aurait été appliquée sans mode test / alerte seule
 * @param totalFlags nombre de détections de ce check depuis le début du suivi
 */
public record ViolationResult(
        String check,
        double vl,
        Severity severity,
        Action action,
        Action wouldBe,
        int totalFlags) {
}
