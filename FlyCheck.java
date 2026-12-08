package fr.nightguard.checks.movement;

import fr.nightguard.NightGuard;
import fr.nightguard.checks.Check;
import fr.nightguard.configuration.Settings;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Locale;

/**
 * Détecte le vol, le vol stationnaire et les chutes anormalement lentes en comparant le déplacement
 * vertical réel à la trajectoire vanilla (gravité 0,08, frottement 0,98).
 *
 * <p>Limites : un cheat qui reproduit exactement la physique vanilla n'est pas détecté ; les
 * mécaniques non couvertes par des exemptions (mods de serveur, plugins déplaçant les joueurs sans
 * téléportation) peuvent provoquer des détections isolées, d'où le système de buffer et de VL.
 */
public final class FlyCheck extends Check {

    /** Nombre minimal de ticks en l'air avant d'appliquer la prédiction (la physique doit être établie). */
    private static final int MIN_AIR_TICKS_FOR_PREDICTION = 3;

    public FlyCheck(NightGuard plugin) {
        super(plugin, "Fly");
    }

    @Override
    public boolean isEnabled() {
        return plugin.settings().flyEnabled;
    }

    public void onMove(MoveContext ctx) {
        MovementData d = ctx.data;
        Settings s = plugin.settings();

        if (ctx.onGround || d.airTicks == 0) {
            d.flyBuffer = Math.max(0, d.flyBuffer - 1);
            return;
        }
        if (ctx.ticks > 1.5) {
            return; // cadence de paquets irrégulière : prédiction impossible
        }

        double tolerance = LagCompensation.verticalTolerance(s.flyVerticalTolerance, ctx.ping, ctx.tps);
        boolean anomaly;
        String reason;
        if (d.airTicks == 1) {
            int jumpAmp = amplifier(ctx.player.getPotionEffect(PotionEffectType.JUMP_BOOST));
            anomaly = MovementRules.illegalFirstAscent(ctx.dy, jumpAmp, tolerance + 0.05);
            reason = String.format(Locale.ROOT, "Saut trop haut (dy=%.3f, max=%.3f)", ctx.dy, MovementRules.maxJumpDy(jumpAmp));
        } else if (d.airTicks >= MIN_AIR_TICKS_FOR_PREDICTION) {
            anomaly = MovementRules.exceedsPrediction(ctx.dy, d.lastDy, tolerance);
            reason = String.format(Locale.ROOT, "Trajectoire verticale impossible (dy=%.3f, attendu=%.3f, air=%d)",
                    ctx.dy, MovementRules.expectedDy(d.lastDy), d.airTicks);
        } else {
            return;
        }

        if (!anomaly) {
            d.flyBuffer = Math.max(0, d.flyBuffer - 0.5);
            return;
        }

        // Anomalie candidate : on ne paie le coût de l'analyse des blocs que maintenant.
        Surroundings around = ctx.surroundings();
        if (around.explainsVerticalAnomaly()) {
            d.flyBuffer = 0;
            if (around.bounceBlock()) {
                d.grace(System.currentTimeMillis(), s.graceBounceMs);
            }
            return;
        }
        // Le client affirme être au sol alors que le serveur ne voit aucun support : seule une
        // entité-support (bateau, shulker) aurait pu l'expliquer, déjà couverte ci-dessus.
        d.flyBuffer += 1;
        if (d.flyBuffer >= s.flyBufferThreshold) {
            d.flyBuffer = s.flyBufferThreshold / 2.0;
            flag(ctx.player, s.flyWeight, reason);
        }
    }

    private static int amplifier(PotionEffect effect) {
        return effect == null ? -1 : effect.getAmplifier();
    }
}
