package fr.arbres;

import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Leaves;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Arbre de marais réaliste : tronc tordu qui penche, grosses racines en arcs-boutants qui plongent dans la vase et l'eau,
 * branches basses, feuillage irrégulier et lianes qui pendent.
 */
final class SwampTree {
    private SwampTree() {}

    private static BlockData log(Material m, Axis a) {
        BlockData d = m.createBlockData();
        if (d instanceof Orientable o) o.setAxis(a);
        return d;
    }

    private static boolean free(Material m) {
        return m != null && (m.isAir() || Blocks.replaceable(m) || Blocks.liquid(m) || Blocks.ground(m) || m == Material.MUD);
    }

    private static void putLog(Canvas cv, int x, int y, int z, Axis a) {
        Material cur = cv.type(x, y, z);
        if (!free(cur)) return;
        cv.set(x, y, z, log(Material.OAK_LOG, a));
    }

    private static void putRootTip(Canvas cv, int x, int y, int z) {
        Material cur = cv.type(x, y, z);
        if (!free(cur)) return;
        Material r = Material.getMaterial("MANGROVE_ROOTS");
        if (r == null) {
            cv.set(x, y, z, log(Material.OAK_LOG, Axis.Y));
            return;
        }
        BlockData d = r.createBlockData();
        if (d instanceof Waterlogged w && Blocks.liquid(cur)) w.setWaterlogged(true);
        cv.set(x, y, z, d);
    }

    private static Axis horizontal(double dx, double dz) {
        return Math.abs(dx) > Math.abs(dz) ? Axis.X : Axis.Z;
    }

    /** by = hauteur du premier tronc (le sol est en by - 1), th = épaisseur du tronc (1 ou 2). */
    static void place(Canvas cv, Random r, int bx, int by, int bz, int th) {
        // terre racinée sous le pied : marque l'arbre comme déjà converti
        BlockData marker = Material.ROOTED_DIRT.createBlockData();
        for (int a = 0; a < th; a++) {
            for (int b = 0; b < th; b++) {
                Material under = cv.type(bx + a, by - 1, bz + b);
                if (under != null && (Blocks.ground(under) || under == Material.MUD)) cv.set(bx + a, by - 1, bz + b, marker);
            }
        }
        // vase autour du pied
        BlockData mud = Material.MUD.createBlockData();
        for (int dx = -3; dx <= 4; dx++) {
            for (int dz = -3; dz <= 4; dz++) {
                if (dx * dx + dz * dz > 11 || r.nextDouble() > 0.5) continue;
                Material under = cv.type(bx + dx, by - 1, bz + dz);
                Material above = cv.type(bx + dx, by, bz + dz);
                if (under != null && (under == Material.GRASS_BLOCK || under == Material.DIRT) && above != null && (above.isAir() || Blocks.replaceable(above))) {
                    cv.set(bx + dx, by - 1, bz + dz, mud);
                }
            }
        }

        // tronc : penché et tordu
        int h = 9 + r.nextInt(5) + (th == 2 ? 3 : 0);
        double ang = r.nextDouble() * Math.PI * 2;
        double lean = 1.5 + r.nextDouble() * 3.0;
        double wob = r.nextDouble() * 6.28;
        int[] tx = new int[h], tz = new int[h];
        for (int i = 0; i < h; i++) {
            double t = i / (double) h;
            double off = lean * t * t + Math.sin(i * 0.9 + wob) * 0.45 * t;
            tx[i] = bx + (int) Math.round(Math.cos(ang) * off);
            tz[i] = bz + (int) Math.round(Math.sin(ang) * off);
            for (int a = 0; a < th; a++) {
                for (int b = 0; b < th; b++) putLog(cv, tx[i] + a, by + i, tz[i] + b, Axis.Y);
            }
        }

        // racines en arcs-boutants
        double cxm = bx + (th - 1) / 2.0, czm = bz + (th - 1) / 2.0;
        int roots = 5 + r.nextInt(3);
        double a0 = r.nextDouble() * 6.28;
        for (int k = 0; k < roots; k++) {
            double a = a0 + k * 6.2832 / roots + (r.nextDouble() - 0.5) * 0.6;
            double cdx = Math.cos(a), cdz = Math.sin(a);
            int len = 3 + r.nextInt(4) + (th == 2 ? 1 : 0);
            Axis ax = horizontal(cdx, cdz);
            for (int t = 1; t <= len; t++) {
                double d = t + (th - 1) / 2.0 + 0.5;
                int x = (int) Math.round(cxm + cdx * d), z = (int) Math.round(czm + cdz * d);
                int y = t >= 3 ? by - 1 : by;
                if (t == 1 && r.nextDouble() < 0.75) putLog(cv, x, by + 1, z, Axis.Y); // épaulement contre le tronc
                if (t == len) {
                    putRootTip(cv, x, y, z);
                    putRootTip(cv, x, y - 1, z);
                } else {
                    putLog(cv, x, y, z, ax);
                    if (t >= 3) putRootTip(cv, x, y - 1, z);
                }
            }
        }

        // branches et centres de feuillage
        List<double[]> crowns = new ArrayList<>();
        crowns.add(new double[] {tx[h - 1] + (th - 1) / 2.0, by + h, tz[h - 1] + (th - 1) / 2.0, 3.6 + r.nextDouble()});
        int nb = 3 + r.nextInt(3);
        for (int k = 0; k < nb; k++) {
            int i0 = (int) (h * (0.45 + r.nextDouble() * 0.4));
            double a = r.nextDouble() * 6.28;
            double dx = Math.cos(a), dz = Math.sin(a);
            int len = 3 + r.nextInt(3);
            Axis ax = horizontal(dx, dz);
            int ex = tx[i0], ey = by + i0, ez = tz[i0];
            for (int t = 1; t <= len; t++) {
                ex = tx[i0] + (int) Math.round(dx * t);
                ez = tz[i0] + (int) Math.round(dz * t);
                ey = by + i0 + t / 2;
                putLog(cv, ex, ey, ez, ax);
            }
            crowns.add(new double[] {ex, ey + 1, ez, 2.3 + r.nextDouble() * 0.9});
        }

        // feuillage irrégulier (feuilles persistantes : elles ne disparaissent jamais)
        BlockData leaf = Material.OAK_LEAVES.createBlockData();
        if (leaf instanceof Leaves l) {
            l.setPersistent(true);
            l.setDistance(1);
        }
        Set<Long> leaves = new HashSet<>();
        List<int[]> placed = new ArrayList<>();
        for (double[] c : crowns) {
            int R = (int) Math.ceil(c[3]) + 1;
            for (int dx = -R; dx <= R; dx++) {
                for (int dy = -R; dy <= R; dy++) {
                    for (int dz = -R; dz <= R; dz++) {
                        double e = Math.sqrt(dx * dx + sq(dy * 1.5) + dz * dz);
                        if (e > c[3] - (r.nextDouble() < 0.22 ? 0.9 : 0.0)) continue;
                        int x = (int) Math.round(c[0]) + dx, y = (int) Math.round(c[1]) + dy, z = (int) Math.round(c[2]) + dz;
                        Material cur = cv.type(x, y, z);
                        if (cur == null || !(cur.isAir() || Blocks.replaceable(cur))) continue;
                        cv.set(x, y, z, leaf);
                        leaves.add(key(x, y, z));
                        placed.add(new int[] {x, y, z});
                    }
                }
            }
        }

        // lianes qui pendent des feuilles
        int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        BlockFace[] faces = {BlockFace.EAST, BlockFace.WEST, BlockFace.SOUTH, BlockFace.NORTH};
        for (int[] p : placed) {
            if (r.nextDouble() > 0.28) continue;
            int x = p[0], y = p[1] - 1, z = p[2];
            Material below = cv.type(x, y, z);
            if (below == null || !below.isAir()) continue;
            int side = -1;
            for (int s = 0; s < 4; s++) {
                if (leaves.contains(key(x + sides[s][0], y, z + sides[s][1]))) {
                    side = s;
                    break;
                }
            }
            if (side < 0) continue;
            int len = 2 + r.nextInt(5);
            for (int i = 0; i < len; i++) {
                Material m = cv.type(x, y - i, z);
                if (m == null || !m.isAir()) break;
                BlockData v = Material.VINE.createBlockData();
                if (v instanceof MultipleFacing mf) mf.setFace(faces[side], true);
                cv.set(x, y - i, z, v);
            }
        }
    }

    private static double sq(double v) {
        return v * v;
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (long) (y + 64);
    }
}
