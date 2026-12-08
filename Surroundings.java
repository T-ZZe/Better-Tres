package fr.nightguard.checks.movement;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.util.BoundingBox;

/**
 * Blocs et entités autour du joueur susceptibles de justifier un mouvement inhabituel. Ne charge
 * jamais de chunk : les blocs en chunk non chargé sont ignorés.
 */
public record Surroundings(
        boolean liquid,
        boolean climbable,
        boolean slowingBlock,
        boolean bubbleColumn,
        boolean bounceBlock,
        boolean pistonNearby,
        boolean ice,
        boolean soulSpeedBlock,
        boolean entitySupport) {

    public boolean explainsVerticalAnomaly() {
        return liquid || climbable || slowingBlock || bubbleColumn || bounceBlock || pistonNearby || entitySupport;
    }

    static Surroundings scan(Player player, Location loc) {
        World world = loc.getWorld();
        boolean liquid = false;
        boolean climbable = false;
        boolean slowing = false;
        boolean bubble = false;
        boolean bounce = false;
        boolean piston = false;
        boolean ice = false;
        boolean soul = false;

        int bx = loc.getBlockX();
        int by = loc.getBlockY();
        int bz = loc.getBlockZ();

        // Zone proche : un bloc sous les pieds jusqu'à la tête, rayon 1.
        for (int x = bx - 1; x <= bx + 1; x++) {
            for (int z = bz - 1; z <= bz + 1; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                    continue;
                }
                for (int y = by - 1; y <= by + 2; y++) {
                    Material m = world.getBlockAt(x, y, z).getType();
                    boolean inColumn = x == bx && z == bz;
                    if (m == Material.WATER || m == Material.LAVA) {
                        liquid = true;
                    } else if (Tag.CLIMBABLE.isTagged(m)) {
                        climbable = true;
                    } else if (m == Material.COBWEB || m == Material.HONEY_BLOCK || m == Material.POWDER_SNOW
                            || m == Material.SWEET_BERRY_BUSH) {
                        slowing = true;
                    } else if (m == Material.BUBBLE_COLUMN) {
                        bubble = true;
                    } else if (m == Material.SLIME_BLOCK || Tag.BEDS.isTagged(m)) {
                        bounce = true;
                    }
                    if (y <= by && (inColumn || y == by - 1)) {
                        if (Tag.ICE.isTagged(m)) {
                            ice = true;
                        } else if (m == Material.SOUL_SAND || m == Material.SOUL_SOIL) {
                            soul = true;
                        }
                    }
                }
            }
        }

        // Zone large pour les pistons : rayon 2.
        for (int x = bx - 2; x <= bx + 2 && !piston; x++) {
            for (int z = bz - 2; z <= bz + 2 && !piston; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                    continue;
                }
                for (int y = by - 1; y <= by + 2; y++) {
                    Material m = world.getBlockAt(x, y, z).getType();
                    if (m == Material.PISTON || m == Material.STICKY_PISTON
                            || m == Material.PISTON_HEAD || m == Material.MOVING_PISTON) {
                        piston = true;
                        break;
                    }
                }
            }
        }

        BoundingBox box = player.getBoundingBox().expand(0.3, 0.6, 0.3);
        boolean support = !world.getNearbyEntities(box, en -> en instanceof Boat || en instanceof Shulker).isEmpty();
        return new Surroundings(liquid, climbable, slowing, bubble, bounce, piston, ice, soul, support);
    }

    /** Support solide sous les pieds, déterminé par le serveur (pas par le drapeau onGround du client). */
    public static boolean serverOnGround(Location loc) {
        World world = loc.getWorld();
        double[] offsets = {-0.29, 0.0, 0.29};
        double feetY = loc.getY() - 0.1;
        for (double ox : offsets) {
            for (double oz : offsets) {
                int x = (int) Math.floor(loc.getX() + ox);
                int z = (int) Math.floor(loc.getZ() + oz);
                if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                    return true; // en cas de doute, ne jamais accuser
                }
                Block block = world.getBlockAt(x, (int) Math.floor(feetY), z);
                if (!block.isPassable() && !block.isLiquid()) {
                    return true;
                }
                // Clôtures, murs et portillons : collision de 1,5 bloc de haut.
                Block below = world.getBlockAt(x, (int) Math.floor(feetY) - 1, z);
                Material m = below.getType();
                if (Tag.FENCES.isTagged(m) || Tag.WALLS.isTagged(m) || Tag.FENCE_GATES.isTagged(m)) {
                    return true;
                }
            }
        }
        return false;
    }
}
