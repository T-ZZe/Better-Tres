package fr.nightguard.violations;

import java.util.ArrayList;
import java.util.List;

/**
 * Paramètres du système de violations.
 *
 * @param warningThreshold  VL à partir duquel la sévérité passe à MEDIUM
 * @param kickThreshold     VL à partir duquel la sévérité passe à HIGH
 * @param banThreshold      points cumulés (non remis à zéro par un kick) nécessaires pour un ban
 * @param minFlagsForBan    nombre minimal de détections cumulées avant tout ban
 * @param kickResetRatio    après un kick, le VL est ramené à kickThreshold * ratio
 * @param automaticKick     autorise le kick automatique
 * @param automaticBan      autorise le ban automatique
 * @param decayEnabled      active la décroissance
 * @param decayPerMinute    VL retirés par minute
 * @param testMode          aucune sanction, la sanction qui AURAIT été appliquée est seulement indiquée
 * @param alertOnly         aucune sanction, alertes seulement
 */
public record ViolationSettings(
        double warningThreshold,
        double kickThreshold,
        double banThreshold,
        int minFlagsForBan,
        double kickResetRatio,
        boolean automaticKick,
        boolean automaticBan,
        boolean decayEnabled,
        double decayPerMinute,
        boolean testMode,
        boolean alertOnly) {

    public static ViolationSettings defaults() {
        return new ViolationSettings(5, 15, 50, 20, 0.5, true, false, true, 0.5, true, false);
    }

    /** Retourne la liste des incohérences (vide si les valeurs sont valides). */
    public List<String> validate() {
        List<String> errors = new ArrayList<>();
        if (warningThreshold <= 0) {
            errors.add("violations.warning-threshold doit être > 0");
        }
        if (kickThreshold <= warningThreshold) {
            errors.add("violations.kick-threshold doit être > warning-threshold");
        }
        if (banThreshold <= kickThreshold) {
            errors.add("violations.ban-threshold doit être > kick-threshold");
        }
        if (minFlagsForBan < 1) {
            errors.add("violations.min-flags-for-ban doit être >= 1");
        }
        if (kickResetRatio < 0 || kickResetRatio >= 1) {
            errors.add("violations.kick-reset-ratio doit être dans [0 ; 1[");
        }
        if (decayPerMinute < 0) {
            errors.add("violations.decay-per-minute doit être >= 0");
        }
        return errors;
    }
}
