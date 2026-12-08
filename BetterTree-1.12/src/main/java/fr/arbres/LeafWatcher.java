package fr.arbres;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Quand un arbre n'a plus aucun tronc (abattu, brûlé, explosé), toutes ses feuilles disparaissent d'un coup,
 * au lieu de rester en l'air (feuilles persistantes des arbres du plugin) ou de se dégrader lentement.
 */
final class LeafWatcher implements Listener {
    private static final int MAX_LEAVES = 2500;
    private static final int[][] N6 = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private final JavaPlugin plugin;
    volatile boolean enabled = true;
    volatile boolean drops = true;
    private final List<Location> pending = new ArrayList<>();
    private boolean scheduled = false;

    LeafWatcher(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (Blocks.anyLog(e.getBlock().getType())) queue(e.getBlock().getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (Blocks.anyLog(e.getBlock().getType())) queue(e.getBlock().getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        for (Block b : e.blockList()) if (Blocks.anyLog(b.getType())) queue(b.getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        for (Block b : e.blockList()) if (Blocks.anyLog(b.getType())) queue(b.getLocation());
    }

    private void queue(Location loc) {
        if (!enabled) return;
        synchronized (pending) {
            pending.add(loc);
            if (scheduled) return;
            scheduled = true;
        }
        // un tick plus tard : le tronc est vraiment parti
        Bukkit.getScheduler().runTask(plugin, this::process);
    }

    private void process() {
        List<Location> list;
        synchronized (pending) {
            list = new ArrayList<>(pending);
            pending.clear();
            scheduled = false;
        }
        Set<Long> done = new HashSet<>();
        for (Location loc : list) {
            World w = loc.getWorld();
            if (w == null) continue;
            int bx = loc.getBlockX(), by = loc.getBlockY(), bz = loc.getBlockZ();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        int x = bx + dx, y = by + dy, z = bz + dz;
                        if (y < w.getMinHeight() || y >= w.getMaxHeight() || !w.isChunkLoaded(x >> 4, z >> 4)) continue;
                        Block b = w.getBlockAt(x, y, z);
                        if (!Blocks.leaf(b.getType()) || done.contains(key(x, y, z))) continue;
                        checkCluster(w, b, done);
                    }
                }
            }
        }
    }

    /** Amas de feuilles collées entre elles : s'il ne touche aucun tronc, tout part. */
    private void checkCluster(World w, Block start, Set<Long> done) {
        List<Block> leaves = new ArrayList<>();
        ArrayDeque<Block> q = new ArrayDeque<>();
        boolean alive = false;
        done.add(key(start.getX(), start.getY(), start.getZ()));
        leaves.add(start);
        q.add(start);
        while (!q.isEmpty()) {
            Block b = q.poll();
            for (int[] d : N6) {
                int x = b.getX() + d[0], y = b.getY() + d[1], z = b.getZ() + d[2];
                if (y < w.getMinHeight() || y >= w.getMaxHeight()) continue;
                if (!w.isChunkLoaded(x >> 4, z >> 4)) {
                    alive = true; // on ne sait pas : on ne touche à rien
                    continue;
                }
                Block nb = w.getBlockAt(x, y, z);
                Material t = nb.getType();
                if (Blocks.leaf(t)) {
                    if (done.add(key(x, y, z))) {
                        leaves.add(nb);
                        q.add(nb);
                    }
                } else if (Blocks.anyLog(t)) {
                    alive = true;
                }
            }
            if (leaves.size() > MAX_LEAVES) {
                alive = true;
                break;
            }
            if (alive) break;
        }
        if (alive) return;
        for (Block b : leaves) {
            Block up = b.getRelative(0, 1, 0);
            if (up.getType() == Material.SNOW) up.setType(Material.AIR);
            if (drops) b.breakNaturally();
            else b.setType(Material.AIR);
        }
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (long) ((y + 2048) & 0xFFF);
    }
}
