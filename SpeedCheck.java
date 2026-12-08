package fr.nightguard.checks.movement;

import fr.nightguard.NightGuard;
import fr.nightguard.checks.Check;
import fr.nightguard.configuration.Settings;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Locale;

/**
 * Détecte les déplacements horizontaux trop rapides (speed, bunny-hop abusif, téléportations en
 * douceur). La limite est volontairement généreuse pour éviter les faux positifs.
 *
 * <p>Limites : un speed très modéré, inférieur à la limite configurée, n'est pas détecté. Un cheat
 * de type « timer » (paquets plus fréquents) n'est pas couvert dans cette version.
 */
public final class SpeedCheck extends Check {

    public SpeedCheck(NightGuard plugin) {
        super(plugin, "Speed");
    }

    @Override
    public boolean isEnabled() {
        return plugin.settings().speedEnabled;
    }

    public void onMove(MoveContext ctx) {
        MovementData d = ctx.data;
        Settings s = plugin.settings();

        double perTick = ctx.horizontal / ctx.ticks;
        int speedAmp = amplifier(ctx.player.getPotionEffect(PotionEffectType.SPEED));
        double lag = LagCompensation.horizontalMultiplier(ctx.ping, ctx.tps);
        double walk = ctx.player.getWalkSpeed();

        double quickLimit = MovementRules.maxHorizontal(walk, speedAmp, s.speedMaxHorizontal, false, false) * lag;
        if (perTick <= quickLimit) {
            d.speedBuffer = Math.max(0, d.speedBuffer - 0.25);
            return;
        }

        // Dépassement candidat : prise en compte de la glace et du soul speed.
        Surroundings around = ctx.surroundings();
        if (around.bounceBlock() || around.pistonNearby()) {
            d.speedBuffer = 0;
            return;
        }
        double limit = MovementRules.maxHorizontal(walk, speedAmp, s.speedMaxHorizontal,
                around.ice(), around.soulSpeedBlock()) * lag;
        if (perTick <= limit) {
            d.speedBuffer = Math.max(0, d.speedBuffer - 0.25);
            return;
        }

        d.speedBuffer += 1;
        if (d.speedBuffer >= s.speedBufferThreshold) {
            d.speedBuffer = s.speedBufferThreshold / 2.0;
            flag(ctx.player, s.speedWeight, String.format(Locale.ROOT,
                    "Vitesse horizontale %.3f b/tick (max %.3f)", perTick, limit));
        }
    }

    private static int amplifier(PotionEffect effect) {
        return effect == null ? -1 : effect.getAmplifier();
    }
}
