package fr.arbres;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /locates <canyon|terrasses|volcan> : coordonnées du biome rare le plus proche. */
final class LocateCommand implements CommandExecutor, TabCompleter {

    private static final List<String> NAMES = List.of("canyon", "terrasses", "volcan");

    private static BiomeGen.Kind kindOf(String s) {
        return switch (s.toLowerCase(Locale.ROOT)) {
            case "canyon", "canyons", "gres", "grès" -> BiomeGen.CANYON;
            case "terrasses", "terrasse", "terraces", "calcaire", "calcaires" -> BiomeGen.TERRACE;
            case "volcan", "volcans", "volcano", "volcanique", "volcaniques" -> BiomeGen.VOLCANO;
            default -> null;
        };
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("§cCommande réservée aux joueurs.");
            return true;
        }
        BiomeGen.Kind kind = args.length == 0 ? null : kindOf(args[0]);
        if (kind == null) {
            p.sendMessage("§eUtilisation : §f/" + label + " <canyon|terrasses|volcan>");
            return true;
        }
        World w = p.getWorld();
        if (w.getEnvironment() != World.Environment.NORMAL) {
            p.sendMessage("§cLes biomes rares n'existent que dans le monde normal (Overworld).");
            return true;
        }
        if (!BiomeGen.enabled || !kind.on) {
            p.sendMessage("§cCe biome est désactivé dans la configuration.");
            return true;
        }
        BiomeGen.Zone z = BiomeGen.nearest(kind, w.getSeed(), p.getLocation().getX(), p.getLocation().getZ());
        if (z == null) {
            p.sendMessage("§cAucun biome de ce type trouvé à proximité.");
            return true;
        }
        int x = (int) Math.round(z.cx), zz = (int) Math.round(z.cz);
        int dist = (int) Math.round(Math.sqrt(Math.pow(z.cx - p.getLocation().getX(), 2) + Math.pow(z.cz - p.getLocation().getZ(), 2)));
        p.sendMessage(Component.text(kind.label + " le plus proche : ", NamedTextColor.GREEN)
                .append(Component.text("X " + x + "  Z " + zz, NamedTextColor.WHITE)
                        .clickEvent(ClickEvent.suggestCommand("/tp @s " + x + " 200 " + zz)))
                .append(Component.text("  (à " + dist + " blocs)", NamedTextColor.GRAY)));
        p.sendMessage(Component.text("C'est le centre du biome. Il n'existe que dans les chunks générés après l'installation du plugin.", NamedTextColor.DARK_GRAY));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length != 1) return out;
        for (String s : NAMES) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        return out;
    }
}
