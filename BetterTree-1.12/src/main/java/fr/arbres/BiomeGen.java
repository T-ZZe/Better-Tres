package fr.arbres;

import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Biome;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Biomes rares : canyons de grès, terrasses calcaires, montagnes volcaniques.
 *
 * Principe : le plugin ne peut pas créer de vrais biomes sans datapack, alors on remodèle le terrain des NOUVEAUX chunks.
 * Les zones sont placées par UNE grille commune (une seule zone possible par "cellule", avec une probabilité), donc deux biomes rares ne se touchent jamais et chaque colonne de blocs
 * est calculée uniquement à partir de ses coordonnées : les chunks voisins se raccordent donc sans coupure.
 */
final class BiomeGen {
    private BiomeGen() {}

    private static final int NONE = Integer.MIN_VALUE;

    // ------------------------------------------------------------------ configuration

    static final class Kind {
        final String name;
        final String label;
        final long salt;
        boolean on = true;
        int radius;
        /** Poids dans le tirage du type de zone (le volcan est plus rare). */
        double weight = 1.0;

        Kind(String name, String label, long salt, int radius) {
            this.name = name;
            this.label = label;
            this.salt = salt;
            this.radius = radius;
        }
    }

    static volatile boolean enabled = false;
    static volatile boolean setBiomes = true;
    static volatile int terraceBaseY = 70;
    /** Multiplicateur de l'or visible dans les grottes sous le volcan (1 = désactivé). */
    static volatile int goldMultiplier = 4;
    /** Probabilité qu'une zone de terrasses ait une statue dorée en son centre. */
    static volatile double statueChance = 0.05;
    /** true = feuilles d'arbre en os en corail mort (grises, stables) ; false = corail vivant (peut grisonner hors de l'eau). */
    static volatile boolean deadCoral = true;
    static volatile int terraceHeight = 24;
    /** Probabilité qu'une cellule de la grille contienne un biome rare (un seul par cellule, donc jamais deux qui se chevauchent). */
    static volatile double chance = 0.65;
    /** Côté d'une cellule, multiple de 16. */
    static volatile int cellSize = 2176;

    static final Kind CANYON = new Kind("canyon", "Canyon de grès", 0x1A2B3C4DL, 300);
    static final Kind TERRACE = new Kind("terraces", "Terrasses calcaires", 0x2B3C4D5EL, 130);
    static final Kind VOLCANO = new Kind("volcano", "Montagne volcanique", 0x3C4D5E6FL, 190);
    static final Kind[] KINDS = {CANYON, TERRACE, VOLCANO};

    static void load(FileConfiguration c) {
        enabled = c.getBoolean("rare-biomes.generate", false);
        setBiomes = c.getBoolean("rare-biomes.set-biomes", true);
        chance = Math.max(0.0, Math.min(1.0, c.getDouble("rare-biomes.chance", 0.65)));
        terraceBaseY = c.getInt("rare-biomes.terraces.base-y", 70);
        statueChance = Math.max(0, Math.min(1, c.getDouble("rare-biomes.terraces.statue-chance", 0.05)));
        goldMultiplier = Math.max(1, Math.min(20, c.getInt("rare-biomes.volcano.gold-multiplier", 4)));
        terraceHeight = Math.max(8, Math.min(48, c.getInt("rare-biomes.terraces.height", 24)));
        deadCoral = c.getBoolean("rare-biomes.volcano.dead-coral", true);
        // taille de cellule FIXE : la changer déplacerait toutes les zones et créerait des raccords coupés avec les chunks déjà générés
        cellSize = (Math.max(1024, c.getInt("rare-biomes.cell-size", 2176)) / 16) * 16;
        int maxAllowed = (int) (cellSize / 7.2);
        for (Kind k : KINDS) {
            String p = "rare-biomes." + k.name + ".";
            k.on = c.getBoolean(p + "enabled", true);
            k.radius = Math.max(40, Math.min(maxAllowed, c.getInt(p + "radius", k.radius)));
            k.weight = Math.max(0.0, c.getDouble(p + "weight", k == VOLCANO ? 0.2 : 1.0));
        }
    }

    // ------------------------------------------------------------------ outils

    static double hash(long seed, int x, int y, int z) {
        long h = seed;
        h ^= x * 0x9E3779B97F4A7C15L;
        h = Long.rotateLeft(h, 31) * 0xBF58476D1CE4E5B9L;
        h ^= y * 0x94D049BB133111EBL;
        h = Long.rotateLeft(h, 27) * 0x9E3779B97F4A7C15L;
        h ^= z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h >>> 11) * (1.0 / (1L << 53));
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static double fade(double t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    private static double clamp01(double t) {
        return t < 0 ? 0 : (t > 1 ? 1 : t);
    }

    private static double smooth(double t) {
        t = clamp01(t);
        return t * t * (3 - 2 * t);
    }

    private static double sq(double v) {
        return v * v;
    }

    /** Bruit de valeur lisse, entre 0 et 1. */
    static double vn(long seed, double a, double b) {
        int ia = (int) Math.floor(a), ib = (int) Math.floor(b);
        double u = fade(a - ia), v = fade(b - ib);
        double h00 = hash(seed, ia, 0, ib), h10 = hash(seed, ia + 1, 0, ib);
        double h01 = hash(seed, ia, 0, ib + 1), h11 = hash(seed, ia + 1, 0, ib + 1);
        return lerp(lerp(h00, h10, u), lerp(h01, h11, u), v);
    }

    static double fbm(long seed, double a, double b, int oct) {
        double sum = 0, amp = 1, norm = 0, f = 1;
        for (int o = 0; o < oct; o++) {
            sum += vn(seed + o * 101L, a * f, b * f) * amp;
            norm += amp;
            amp *= 0.5;
            f *= 2.0;
        }
        return sum / norm;
    }

    private static final Map<Material, BlockData> DATA = new ConcurrentHashMap<>();
    private static final Map<Material, BlockData> LEAF_DATA = new ConcurrentHashMap<>();

    private static BlockData bd(Material m) {
        return DATA.computeIfAbsent(m, Material::createBlockData);
    }

    private static BlockData leafData(Material m) {
        return LEAF_DATA.computeIfAbsent(m, mm -> {
            BlockData d = mm.createBlockData();
            if (d instanceof Leaves l) l.setPersistent(true);
            return d;
        });
    }

    private static void put(Canvas cv, int x, int y, int z, Material m) {
        cv.set(x, y, z, bd(m));
    }

    private static void putLeaf(Canvas cv, int x, int y, int z, Material m) {
        cv.set(x, y, z, leafData(m));
    }

    private static Material mat(String name, Material fallback) {
        Material m = Material.getMaterial(name);
        return m == null ? fallback : m;
    }

    private static final Map<String, Biome> BIOMES = new ConcurrentHashMap<>();

    static Biome biomeOf(String key) {
        Biome b = BIOMES.get(key);
        if (b != null) return b;
        try {
            b = Registry.BIOME.get(NamespacedKey.minecraft(key));
        } catch (Throwable t) {
            b = null;
        }
        if (b != null) BIOMES.put(key, b);
        return b;
    }

    /** Premier bloc solide en descendant (feuillage, herbes ignorés). Eau => NONE, sauf si liquidAsAir. */
    private static int top(Canvas cv, int x, int z, boolean liquidAsAir) {
        int y = cv.topY(x, z);
        while (y > cv.minY()) {
            Material m = cv.type(x, y, z);
            if (m == null) return NONE;
            if (m.isAir() || Blocks.leaf(m) || Blocks.log(m) || Blocks.replaceable(m)) {
                y--;
                continue;
            }
            if (Blocks.liquid(m)) {
                if (liquidAsAir) {
                    y--;
                    continue;
                }
                return NONE;
            }
            return y;
        }
        return NONE;
    }

    /** Retire arbres et plantes dans la colonne ; un arbre touché est retiré en entier (pas d'arbre coupé en deux). */
    private static void clearAbove(Canvas cv, int x, int z, int from, int to) {
        int hi = Math.min(to, cv.maxY() - 1);
        for (int y = from; y <= hi; y++) {
            Material m = cv.type(x, y, z);
            if (m == null) return;
            if (m.isAir()) continue;
            if (Blocks.leaf(m) || Blocks.anyLog(m)) {
                removeTree(cv, x, y, z);
                // filet de sécurité : si la recherche s'est arrêtée, ce bloc-ci part quand même (jamais de morceau d'arbre laissé en l'air)
                Material after = cv.type(x, y, z);
                if (after != null && (Blocks.leaf(after) || Blocks.anyLog(after))) put(cv, x, y, z, Material.AIR);
            } else if (Blocks.replaceable(m)) {
                put(cv, x, y, z, Material.AIR);
            }
        }
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (long) (y + 64);
    }

    private static void removeTree(Canvas cv, int sx, int sy, int sz) {
        Set<Long> seen = SEEN.get();
        int[] budget = BUDGET.get();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[] {sx, sy, sz, 0});
        int[][] nb = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!q.isEmpty() && budget[0] > 0) {
            int[] p = q.poll();
            if (!seen.add(pack(p[0], p[1], p[2]))) continue;
            Material m = cv.type(p[0], p[1], p[2]);
            if (m == null) continue;
            boolean tree = Blocks.leaf(m) || Blocks.anyLog(m);
            // lianes accrochées à l'arbre et neige posée sur ses feuilles : retirées avec lui
            boolean extra = m == Material.VINE || (m == Material.SNOW && p[3] == 1);
            if (!tree && !extra) continue;
            put(cv, p[0], p[1], p[2], Material.AIR);
            budget[0]--;
            for (int[] d : nb) {
                int ny = p[1] + d[1];
                if (ny < cv.minY() || ny >= cv.maxY()) continue;
                q.add(new int[] {p[0] + d[0], ny, p[2] + d[2], d[1]});
            }
        }
    }

    // ------------------------------------------------------------------ zones

    static final class Zone {
        final Kind k;
        final double cx, cz, rad;

        Zone(Kind k, double cx, double cz, double rad) {
            this.k = k;
            this.cx = cx;
            this.cz = cz;
            this.rad = rad;
        }

        /** 0 hors de la zone, jusqu'à 1 au centre. Le bord est déformé par du bruit. */
        double w(int x, int z) {
            return Math.max(0, wRaw(x, z));
        }

        /** Comme w, mais négatif hors de la zone (distance relative au bord). */
        double wRaw(int x, int z) {
            double dx = x - cx, dz = z - cz;
            double warp = (fbm(k.salt, x * 0.011, z * 0.011, 2) - 0.5) * 0.7 + (vn(k.salt + 5, x * 0.045, z * 0.045) - 0.5) * 0.2;
            warp = Math.max(-0.35, Math.min(0.35, warp));
            double d = Math.sqrt(dx * dx + dz * dz) / (rad * (1 + warp));
            return 1 - d;
        }
    }

    /** La zone (au plus une) de la cellule (gx, gz) de la grille commune à tous les biomes rares. */
    static Zone zoneInCell(long seed, int gx, int gz) {
        double total = 0;
        for (Kind k : KINDS) if (k.on) total += k.weight;
        if (total <= 0 || chance <= 0) return null;
        long s = seed ^ 0x5EED1234L;
        if (hash(s, gx, 0, gz) >= chance) return null;
        double pick = hash(s, gx, 9, gz) * total;
        Kind k = null;
        for (Kind kk : KINDS) {
            if (!kk.on) continue;
            k = kk;
            pick -= kk.weight;
            if (pick < 0) break;
        }
        int cell = cellSize;
        double cx = gx * (double) cell + cell * (0.28 + 0.44 * hash(s, gx, 1, gz));
        double cz = gz * (double) cell + cell * (0.28 + 0.44 * hash(s, gx, 2, gz));
        double rad = k.radius * (0.75 + 0.55 * hash(s, gx, 3, gz));
        return new Zone(k, cx, cz, rad);
    }

    /** Zone la plus proche d'un type donné (pour /locates), ou null. */
    static Zone nearest(Kind k, long seed, double px, double pz) {
        int cell = cellSize;
        int pgx = Math.floorDiv((int) Math.floor(px), cell), pgz = Math.floorDiv((int) Math.floor(pz), cell);
        Zone best = null;
        double bd = Double.MAX_VALUE;
        for (int r = 0; r <= 80; r++) {
            for (int gx = pgx - r; gx <= pgx + r; gx++) {
                for (int gz = pgz - r; gz <= pgz + r; gz++) {
                    if (Math.max(Math.abs(gx - pgx), Math.abs(gz - pgz)) != r) continue;
                    Zone z = zoneInCell(seed, gx, gz);
                    if (z == null || z.k != k) continue;
                    double d = Math.sqrt(sq(z.cx - px) + sq(z.cz - pz));
                    if (d < bd) {
                        bd = d;
                        best = z;
                    }
                }
            }
            if (best != null && bd <= r * (double) cell) break;
        }
        return best;
    }

    private static final ThreadLocal<Set<Long>> SEEN = ThreadLocal.withInitial(HashSet::new);
    private static final ThreadLocal<int[]> BUDGET = ThreadLocal.withInitial(() -> new int[1]);

    /** Génère (éventuellement) un biome rare dans ce chunk. Retourne le nombre de colonnes modifiées. */
    static int generate(Canvas cv, int cx, int cz, long seed) {
        if (!enabled) return 0;
        int x0 = cx * 16, z0 = cz * 16;
        Zone zn = zoneInCell(seed, Math.floorDiv(x0, cellSize), Math.floorDiv(z0, cellSize));
        if (zn == null) return 0;
        double d = Math.sqrt(sq(x0 + 8 - zn.cx) + sq(z0 + 8 - zn.cz));
        if (d > zn.rad * 1.65 + 16) return 0;
        SEEN.get().clear();
        BUDGET.get()[0] = 400000;
        try {
            if (zn.k == CANYON) return canyon(cv, zn, seed, x0, z0);
            if (zn.k == TERRACE) return terraces(cv, zn, seed, x0, z0);
            return volcano(cv, zn, seed, x0, z0);
        } finally {
            SEEN.get().clear();
        }
    }

    // ------------------------------------------------------------------ canyon de grès

    private static final Material[] BANDS = {
            Material.RED_SANDSTONE, Material.ORANGE_TERRACOTTA, Material.ORANGE_TERRACOTTA, Material.SMOOTH_RED_SANDSTONE,
            Material.RED_SANDSTONE, Material.TERRACOTTA, Material.RED_SANDSTONE, Material.ORANGE_TERRACOTTA,
            Material.YELLOW_TERRACOTTA, Material.RED_SANDSTONE, Material.SMOOTH_RED_SANDSTONE, Material.RED_TERRACOTTA,
            Material.ORANGE_TERRACOTTA, Material.RED_SANDSTONE};

    /** Strates orange ondulées. */
    private static Material band(long seed, int x, int y, int z) {
        double wob = 6 * vn(seed, x * 0.025, z * 0.025) + 2.5 * vn(seed + 1, x * 0.09 + z * 0.06, y * 0.05);
        int i = (int) Math.floor((y + wob) / 3.0);
        return BANDS[Math.floorMod(i, BANDS.length)];
    }

    private static int canyon(Canvas cv, Zone zn, long seed, int x0, int z0) {
        long sf = seed ^ 0x5A17L, sf2 = seed ^ 0x1357L, sw = seed ^ 0x77C1L, sd = seed ^ 0x3D3DL;
        long sp = seed ^ 0x9911L, sb = seed ^ 0x4B4BL, st = seed ^ 0x2468L, sm = seed ^ 0x6E6EL, sl = seed ^ 0x8A8AL;
        int n = 0;
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = x0 + dx, z = z0 + dz;
                double w = zn.w(x, z);
                if (w <= 0.01) continue;
                int s0 = top(cv, x, z, false);
                if (s0 == NONE) continue;

                // près de l'eau (mer, lac, rivière) le canyon s'efface doucement : pas de mur d'eau ni de falaise nue
                double wf = waterFactor(cv, x, z);
                if (wf <= 0.01) continue;
                double ramp = smooth(Math.min(1, w * 2.2)) * wf;
                // plateau surélevé : de grands mesas rouges d'où les canyons plongent
                int lift = (int) Math.round((18 + 22 * vn(sl, x * 0.008, z * 0.008)) * ramp);
                int s = s0 + lift;
                clearAbove(cv, x, z, s0 + 1, s0 + 60);
                for (int y = s0 + 1; y <= s; y++) put(cv, x, y, z, y == s ? Material.RED_SANDSTONE : band(sb, x, y, z));

                // la ligne f = 0 dessine les couloirs sinueux ; plus f est proche de 0, plus on est au centre du couloir
                double f = (fbm(sf, x * 0.013, z * 0.013, 2) - 0.5) * 2.0 + (vn(sf2, x * 0.035, z * 0.035) - 0.5) * 0.5;
                double af = Math.abs(f);
                double t = (0.08 + 0.30 * Math.pow(vn(sw, x * 0.014, z * 0.014), 1.3)) * ramp;
                double depthMax = 45 + 45 * vn(sd, x * 0.008, z * 0.008);
                int depth = (int) Math.round(depthMax * ramp);
                int floorY = Math.max(Math.max(cv.minY() + 8, s0 - 52), s - depth);
                double phase = 6.0 * vn(sp, x * 0.025, z * 0.025);
                boolean near = af < t * 1.45 + 0.004;
                int paintTo = Math.max(cv.minY(), near ? floorY - 3 : s - 3);
                boolean dither = w < 0.45;
                double span = Math.max(1.0, s - floorY);
                boolean slotFloor = depth > 2 && af < t * g(floorY + 1, s, span, phase);

                for (int y = s; y >= paintTo; y--) {
                    Material cur = cv.type(x, y, z);
                    if (cur == null) continue;
                    // l'eau dans la zone creusée disparaît ; l'eau dans les parois devient de la roche (pas de colonnes d'eau en l'air)
                    boolean carve = depth > 2 && y > floorY && af < t * g(y, s, span, phase);
                    if (carve) {
                        if (!cur.isAir()) put(cv, x, y, z, Material.AIR);
                        continue;
                    }
                    if (cur.isAir()) continue;
                    if (dither && hash(st, x, y, z) > w * 2.2) continue;
                    if (y == floorY && slotFloor) {
                        double pn = vn(sm, x * 0.07, z * 0.07);
                        put(cv, x, y, z, pn < 0.55 ? Material.RED_SAND : (pn < 0.82 ? Material.SAND : Material.SMOOTH_RED_SANDSTONE));
                    } else if (y == s) {
                        double pn = vn(sm, x * 0.08, z * 0.08);
                        put(cv, x, y, z, pn < 0.5 ? Material.RED_SAND : (pn < 0.78 ? Material.RED_SANDSTONE : Material.TERRACOTTA));
                    } else {
                        put(cv, x, y, z, band(sb, x, y, z));
                    }
                }
                // quelques buissons secs
                if (slotFloor) {
                    if (hash(st, x, floorY, z) < 0.008) put(cv, x, floorY + 1, z, Material.DEAD_BUSH);
                } else if (hash(st, x, s + 1, z) < 0.01 && w > 0.3) {
                    Material below = cv.type(x, s, z);
                    if (below == Material.RED_SAND) put(cv, x, s + 1, z, Material.DEAD_BUSH);
                }
                n++;
            }
        }
        return n;
    }

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    /** 0 contre l'eau, 1 à 12 blocs ou plus : regarde le niveau de la mer autour de la colonne. */
    private static double waterFactor(Canvas cv, int x, int z) {
        for (int d = 3; d <= 12; d += 3) {
            for (int[] v : DIRS) {
                for (int y = 62; y <= 63; y++) {
                    Material m = cv.type(x + v[0] * d, y, z + v[1] * d);
                    if (m != null && Blocks.liquid(m)) return smooth((d - 3) / 9.0);
                }
            }
        }
        return 1.0;
    }

    /** Forme verticale des parois : le couloir s'élargit et se resserre, ce qui donne des parois sculptées et des surplombs. */
    private static double g(int y, int s, double depthMax, double phase) {
        double df = (s - y) / Math.max(1.0, depthMax);
        return 0.80 + 0.40 * Math.sin(df * 3.6 + phase);
    }

    // ------------------------------------------------------------------ terrasses calcaires

    private static final int STEP = 2;
    private static final double SKIRT = 0.22;

    private static Material travertine(long seed, int x, int y, int z) {
        double u = hash(seed, x, y, z);
        if (u < 0.60) return Material.CALCITE;
        if (u < 0.74) return Material.DIORITE;
        if (u < 0.82) return Material.SMOOTH_QUARTZ;
        if (u < 0.90) return Material.WHITE_TERRACOTTA;
        return Material.WHITE_CONCRETE;
    }

    /** Hauteur "idéale" (0 .. height) de la colline en terrasses, calculée uniquement à partir de x et z. */
    private static double terraceH(Zone zn, long seed, int x, int z, double w) {
        double wp = w + (vn(seed ^ 0xA1L, x * 0.045, z * 0.045) - 0.5) * 0.2 + (vn(seed ^ 0xB2L, x * 0.16, z * 0.16) - 0.5) * 0.05;
        double prof = clamp01((wp - SKIRT) / (1 - SKIRT) * 1.05);
        return prof * terraceHeight * 0.999;
    }

    /** Niveau de la terrasse, ou -1 dans la jupe (bord de la zone). */
    private static int terraceLevel(Zone zn, long seed, int x, int z) {
        double w = zn.w(x, z);
        if (w < SKIRT) return -1;
        return (int) Math.floor(terraceH(zn, seed, x, z, w) / STEP);
    }

    private static int terraces(Canvas cv, Zone zn, long seed, int x0, int z0) {
        long st = seed ^ 0x7777L, sj = seed ^ 0x8888L, sd = seed ^ 0xDEC0L;
        int base = terraceBaseY;
        int n = 0, fish = 0, axolotls = 0;
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = x0 + dx, z = z0 + dz;
                double w = zn.w(x, z);
                if (w <= 0.01) continue;
                int g = top(cv, x, z, true);
                if (g == NONE) continue;

                if (w < SKIRT) {
                    // jupe : le terrain naturel monte doucement vers le niveau de base
                    double a = smooth(w / SKIRT);
                    int ts = (int) Math.round(g + (base - g) * a);
                    shape(cv, x, z, g, ts, seed ^ 0x9999L);
                    clearAbove(cv, x, z, ts + 1, Math.max(g, ts) + 40);
                    if (hash(st, x, ts, z) < Math.min(1.0, a * 1.3 + 0.1)) put(cv, x, ts, z, travertine(sj, x, ts, z));
                    n++;
                    continue;
                }
                double h = terraceH(zn, seed, x, z, w) / STEP;
                int lvl = (int) Math.floor(h);
                double frac = h - lvl;
                int tread = base + lvl * STEP;
                boolean rim = frac < 0.14
                        || terraceLevel(zn, seed, x + 1, z) < lvl || terraceLevel(zn, seed, x - 1, z) < lvl
                        || terraceLevel(zn, seed, x, z + 1) < lvl || terraceLevel(zn, seed, x, z - 1) < lvl;
                int ts = rim ? tread : tread - 3;
                shape(cv, x, z, g, ts, sj);
                for (int y = ts - 1; y >= ts - 4; y--) {
                    Material m = cv.type(x, y, z);
                    if (m != null && (m.isAir() || Blocks.liquid(m))) put(cv, x, y, z, travertine(sj, x, y, z));
                }
                clearAbove(cv, x, z, ts + 1, Math.max(g, ts) + 40);
                if (!rim) {
                    put(cv, x, tread - 2, z, Material.WATER);
                    put(cv, x, tread - 1, z, Material.WATER);
                    if (setBiomes) {
                        cv.setBiome(x, tread - 2, z, "warm_ocean");
                        cv.setBiome(x, tread - 1, z, "warm_ocean");
                        cv.setBiome(x, tread, z, "warm_ocean");
                    }
                    // vie dans les bassins : herbiers, cornichons de mer, nénuphars, poissons et axolotls
                    double u = hash(sd, x, 1, z);
                    if (u < 0.09) {
                        put(cv, x, tread - 2, z, Material.SEAGRASS);
                    } else if (u < 0.12) {
                        BlockData d = Material.SEA_PICKLE.createBlockData();
                        if (d instanceof Waterlogged wl) wl.setWaterlogged(true);
                        cv.set(x, tread - 2, z, d);
                    } else if (u < 0.17) {
                        put(cv, x, tread, z, Material.LILY_PAD);
                    }
                    if (fish < 16 && hash(sd, x, 2, z) < 0.012) {
                        cv.spawn(x, tread - 2, z, hash(sd, x, 5, z) < 0.15 ? "cod" : "tropical_fish");
                        fish++;
                    }
                    if (axolotls < 5 && hash(sd, x, 3, z) < 0.004) {
                        cv.spawn(x, tread - 2, z, "axolotl");
                        axolotls++;
                    }
                } else {
                    // bords : mousse, azalées, petits arbres fleuris
                    double u = hash(sd, x, 4, z);
                    if (u < 0.18) put(cv, x, ts, z, Material.MOSS_BLOCK);
                    double v = hash(sd, x, 6, z);
                    if (dx >= 3 && dx <= 12 && dz >= 3 && dz <= 12 && hash(sd, x, 8, z) < 0.02) azaleaTree(cv, sd, x, ts, z);
                    else if (v < 0.10) put(cv, x, ts + 1, z, Material.MOSS_CARPET);
                    else if (v < 0.125) put(cv, x, ts + 1, z, Material.AZALEA);
                    else if (v < 0.14) put(cv, x, ts + 1, z, Material.FLOWERING_AZALEA);
                }
                n++;
            }
        }
        // statue dorée, extrêmement rare, au centre de la zone (sur le grand bassin du sommet)
        if (zn.cx >= x0 && zn.cx < x0 + 16 && zn.cz >= z0 && zn.cz < z0 + 16
                && hash(seed ^ 0x57A7L, (int) zn.cx, 0, (int) zn.cz) < statueChance) {
            int xc = Math.max(x0 + 5, Math.min(x0 + 10, (int) zn.cx)), zc = Math.max(z0 + 5, Math.min(z0 + 10, (int) zn.cz));
            double wc = zn.w(xc, zc);
            if (wc >= SKIRT) {
                int tread = base + (int) Math.floor(terraceH(zn, seed, xc, zc, wc) / STEP) * STEP;
                statue(cv, seed, xc, zc, tread);
            }
        }
        return n;
    }

    /** Petit arbre fleuri (azalée) : tronc de chêne, feuillage d'azalée. ts = dernier bloc solide. */
    private static void azaleaTree(Canvas cv, long sd, int x, int ts, int z) {
        Material above = cv.type(x, ts + 1, z);
        if (above == null || !(above.isAir() || Blocks.replaceable(above))) return;
        int h = 3 + (int) (hash(sd, x, 7, z) * 3);
        BlockData logD = Material.OAK_LOG.createBlockData();
        put(cv, x, ts, z, Material.MOSS_BLOCK);
        for (int i = 1; i <= h; i++) cv.set(x, ts + i, z, logD);
        BlockData plain = Material.AZALEA_LEAVES.createBlockData(), flower = Material.FLOWERING_AZALEA_LEAVES.createBlockData();
        if (plain instanceof Leaves l) l.setPersistent(true);
        if (flower instanceof Leaves l) l.setPersistent(true);
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    double e = Math.sqrt(dx * dx + sq(dy * 1.4) + dz * dz);
                    if (e > 2.5 - (hash(sd, x + dx, ts + dy, z + dz) < 0.2 ? 0.8 : 0)) continue;
                    int px = x + dx, py = ts + h + dy, pz = z + dz;
                    Material cur = cv.type(px, py, pz);
                    if (cur == null || !(cur.isAir() || Blocks.replaceable(cur))) continue;
                    cv.set(px, py, pz, hash(sd, px, py, pz) < 0.35 ? flower : plain);
                }
            }
        }
    }

    // ------------------------------------------------------------------ statue dorée

    private static void gold(Canvas cv, int xc, int y0, int zc, int rot, int lx, int ly, int lz, Material m) {
        int rx, rz;
        switch (rot) {
            case 1 -> { rx = -lz; rz = lx; }
            case 2 -> { rx = -lx; rz = -lz; }
            case 3 -> { rx = lz; rz = -lx; }
            default -> { rx = lx; rz = lz; }
        }
        put(cv, xc + rx, y0 + ly, zc + rz, m);
    }

    /** Socle de quartz sur le grand bassin, puis un axolotl ou un poisson tropical en or avec ses détails. */
    private static void statue(Canvas cv, long seed, int xc, int zc, int tread) {
        long s = seed ^ 0x57A7E5L;
        // îlot : calcite sous l'eau, quartz au-dessus, lanternes de mer aux quatre points cardinaux
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > 5.2) continue;
                for (int y = tread - 3; y <= tread - 1; y++) put(cv, xc + dx, y, zc + dz, Material.CALCITE);
                put(cv, xc + dx, tread, zc + dz, d < 1.5 ? Material.CHISELED_QUARTZ_BLOCK : (d > 4.2 ? Material.QUARTZ_BRICKS : Material.SMOOTH_QUARTZ));
                if (d <= 3.6) put(cv, xc + dx, tread + 1, zc + dz, d > 2.8 ? Material.QUARTZ_BRICKS : Material.POLISHED_DIORITE);
                for (int y = tread + 1; y <= tread + 12; y++) {
                    if (d > 3.6 && y == tread + 1) continue;
                    if (d <= 3.6 && y == tread + 1) continue;
                    Material cur = cv.type(xc + dx, y, zc + dz);
                    if (cur != null && Blocks.liquid(cur)) put(cv, xc + dx, y, zc + dz, Material.AIR);
                }
            }
        }
        put(cv, xc + 4, tread + 1, zc, Material.SEA_LANTERN);
        put(cv, xc - 4, tread + 1, zc, Material.SEA_LANTERN);
        put(cv, xc, tread + 1, zc + 4, Material.SEA_LANTERN);
        put(cv, xc, tread + 1, zc - 4, Material.SEA_LANTERN);
        int y0 = tread + 2;
        int rot = (int) (hash(s, xc, 1, zc) * 4);
        Material G = Material.GOLD_BLOCK, R = Material.RAW_GOLD_BLOCK, K = Material.BLACK_CONCRETE;
        if (hash(s, xc, 2, zc) < 0.5) {
            // axolotl : corps, tête, queue à nageoire, pattes, branchies en panache, yeux et taches
            for (int lx = -5; lx <= 7; lx++) {
                for (int ly = 0; ly <= 6; ly++) {
                    for (int lz = -3; lz <= 3; lz++) {
                        boolean body = sq(lx / 3.6) + sq((ly - 2.2) / 1.9) + sq(lz / 2.4) <= 1;
                        boolean head = sq((lx - 4.2) / 2.3) + sq((ly - 2.8) / 1.9) + sq(lz / 2.4) <= 1;
                        if (!body && !head) continue;
                        boolean spot = ly >= 3 && hash(s, xc + lx, y0 + ly, zc + lz) < 0.16;
                        gold(cv, xc, y0, zc, rot, lx, ly, lz, spot ? R : G);
                    }
                }
            }
            for (int t = 0; t <= 6; t++) {
                int lx = -4 - t, ly = 1 + (t > 3 ? 1 : 0);
                gold(cv, xc, y0, zc, rot, lx, ly, 0, G);
                gold(cv, xc, y0, zc, rot, lx, ly + 1, 0, G);
                if (t >= 1 && t <= 5) gold(cv, xc, y0, zc, rot, lx, ly + 2, 0, R);
                if (t <= 2) {
                    gold(cv, xc, y0, zc, rot, lx, ly, 1, G);
                    gold(cv, xc, y0, zc, rot, lx, ly, -1, G);
                }
            }
            for (int lx : new int[] {-2, 2}) {
                for (int lz : new int[] {-3, 3}) {
                    gold(cv, xc, y0, zc, rot, lx, 0, lz, G);
                    gold(cv, xc, y0, zc, rot, lx, 1, lz, G);
                    gold(cv, xc, y0, zc, rot, lx + 1, 0, lz, G);
                }
            }
            for (int side : new int[] {-1, 1}) {
                for (int k = 0; k < 3; k++) {
                    int lx = 2 + k;
                    for (int ly = 3; ly <= 4 + k; ly++) gold(cv, xc, y0, zc, rot, lx, ly, side * 4, R);
                    gold(cv, xc, y0, zc, rot, lx, 5 + k, side * 4, G);
                    gold(cv, xc, y0, zc, rot, lx, 4 + k, side * 3, G);
                }
            }
            for (int side : new int[] {-1, 1}) {
                gold(cv, xc, y0, zc, rot, 6, 3, side, K);
                gold(cv, xc, y0, zc, rot, 6, 3, side * 2, G);
            }
            for (int lz = -1; lz <= 1; lz++) gold(cv, xc, y0, zc, rot, 6, 2, lz, R);
        } else {
            // poisson tropical : corps haut et plat, nageoires dorsale / pectorales / caudale, rayures, œil
            for (int lx = -4; lx <= 4; lx++) {
                for (int ly = 0; ly <= 8; ly++) {
                    for (int lz = -2; lz <= 2; lz++) {
                        if (sq(lx / 3.4) + sq((ly - 3.8) / 2.8) + sq(lz / 1.3) > 1) continue;
                        boolean stripe = lx == -1 || lx == 1;
                        gold(cv, xc, y0, zc, rot, lx, ly, lz, stripe ? R : G);
                    }
                }
            }
            for (int lx = -2; lx <= 2; lx++) {
                gold(cv, xc, y0, zc, rot, lx, 7, 0, R);
                gold(cv, xc, y0, zc, rot, lx, 8, 0, lx == 0 ? G : R);
                if (lx >= -1 && lx <= 1) gold(cv, xc, y0, zc, rot, lx, 9, 0, G);
            }
            for (int t = 1; t <= 5; t++) {
                int lx = -3 - t;
                int lo = (int) Math.round(3.8 - 1 - t * 0.7), hi = (int) Math.round(3.8 + 1 + t * 0.7);
                for (int ly = Math.max(0, lo); ly <= hi; ly++) gold(cv, xc, y0, zc, rot, lx, ly, 0, (ly == lo || ly == hi) ? R : G);
            }
            for (int side : new int[] {-1, 1}) {
                gold(cv, xc, y0, zc, rot, 0, 3, side * 2, G);
                gold(cv, xc, y0, zc, rot, 1, 3, side * 2, G);
                gold(cv, xc, y0, zc, rot, 1, 2, side * 2, R);
                gold(cv, xc, y0, zc, rot, 3, 5, side * 2, K);
            }
            for (int lx = -2; lx <= 2; lx++) gold(cv, xc, y0, zc, rot, lx, 0, 0, G);
        }
    }

    /** Amène la colonne à la hauteur ts : on comble avec de la roche blanche ou on creuse, puis on habille le dessus. */
    private static void shape(Canvas cv, int x, int z, int g, int ts, long sj) {
        if (ts > g) {
            for (int y = g + 1; y <= ts; y++) put(cv, x, y, z, travertine(sj, x, y, z));
        } else if (ts < g) {
            for (int y = ts + 1; y <= g; y++) {
                Material m = cv.type(x, y, z);
                if (m != null && !m.isAir()) put(cv, x, y, z, Material.AIR);
            }
        }
        for (int y = ts; y >= ts - 3; y--) {
            if (cv.type(x, y, z) == null) continue;
            put(cv, x, y, z, travertine(sj, x, y, z));
        }
    }

    // ------------------------------------------------------------------ montagnes volcaniques

    private static Material volcanic(long seed, int x, int y, int z, boolean field) {
        double u = hash(seed ^ 0xCCL, x, y, z);
        if (field) {
            if (u < 0.45) return Material.BLACKSTONE;
            if (u < 0.72) return Material.BASALT;
            if (u < 0.86) return Material.COBBLED_DEEPSLATE;
            return Material.TUFF;
        }
        double p = vn(seed ^ 0xDDL, x * 0.09, z * 0.09);
        if (p < 0.35) return u < 0.5 ? Material.BASALT : (u < 0.8 ? Material.SMOOTH_BASALT : Material.BLACKSTONE);
        if (p < 0.70) return u < 0.45 ? Material.ANDESITE : (u < 0.8 ? Material.TUFF : Material.BASALT);
        return u < 0.5 ? Material.BLACKSTONE : (u < 0.8 ? Material.COBBLED_DEEPSLATE : Material.SMOOTH_BASALT);
    }

    private static int volcano(Canvas cv, Zone zn, long seed, int x0, int z0) {
        long sh = seed ^ 0x3131L, sc = seed ^ 0x4242L, sl = seed ^ 0x5353L, sm = seed ^ 0x6464L, sr = seed ^ 0x7575L;
        Material moss = mat("PALE_MOSS_BLOCK", Material.MOSS_BLOCK);
        Material mossCarpet = mat("PALE_MOSS_CARPET", Material.MOSS_CARPET);
        int[][] gy = new int[16][16], fin = new int[16][16];
        double[][] hv = new double[16][16];
        boolean[][] ok = new boolean[16][16], field = new boolean[16][16], crater = new boolean[16][16];
        int n = 0;
        double Rc = zn.rad * 0.62, rc = zn.rad * 0.12;
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = x0 + dx, z = z0 + dz;
                double w = zn.w(x, z);
                if (w <= 0.01) {
                    // bande autour du volcan : aucun arbre (arbres retirés en entier, jamais coupés en deux)
                    if (zn.wRaw(x, z) > -0.12) {
                        int g0 = top(cv, x, z, false);
                        if (g0 != NONE) clearAbove(cv, x, z, g0 + 1, g0 + 40);
                    }
                    continue;
                }
                int g = top(cv, x, z, true);
                if (g == NONE) continue;
                // sous la mer, le terrain remonte progressivement jusqu'au niveau de la mer : île volcanique, jamais de mur
                int base = g < 64 ? (int) Math.round(g + (64 - g) * smooth(Math.min(1, w * 3))) : g;

                double ramp = smooth(Math.min(1, w * 2.0));
                // collines de cendres
                double hills = fbm(sh, x * 0.016, z * 0.016, 3);
                double hh = Math.min(1, Math.max(0, (hills - 0.47) / 0.40));
                double H = 52 * Math.pow(hh, 1.15) * ramp;
                // grand cône central avec cratère
                double ddx = x - zn.cx, ddz = z - zn.cz;
                double r = Math.sqrt(ddx * ddx + ddz * ddz) + (vn(sc, x * 0.05, z * 0.05) - 0.5) * 14;
                boolean inCrater = false;
                if (r < Rc) {
                    double cone = 78 * Math.pow(1 - r / Rc, 1.3);
                    if (r < rc) {
                        double rimH = 78 * Math.pow(1 - rc / Rc, 1.3);
                        cone = rimH - 26 * (1 - sq(r / rc));
                        inCrater = r < rc * 0.8;
                    }
                    H += cone * smooth(Math.min(1, w * 1.6));
                }
                // champ de lave : bosses de roche noire
                double lump = 4 * Math.pow(vn(sl, x * 0.17, z * 0.17), 2.0) * (1 - Math.min(1, H / 10.0)) * ramp;
                int yF = base + (int) Math.round(H + lump);
                boolean fld = H < 8;

                clearAbove(cv, x, z, g + 1, Math.max(g, yF) + 40);
                for (int y = g + 1; y <= yF; y++) put(cv, x, y, z, volcanic(seed, x, y, z, fld));
                for (int y = g; y >= g - 2; y--) {
                    Material cur = cv.type(x, y, z);
                    if (cur == null || cur.isAir() || Blocks.liquid(cur)) continue;
                    if (y == g && w < 0.3 && hash(sm, x, y, z) > w * 3.3) continue;
                    put(cv, x, y, z, volcanic(seed, x, y, z, fld));
                }
                if (yF < g) {
                    // surface creusée (cratère) : on habille le nouveau dessus
                    for (int y = g; y > yF; y--) {
                        Material cur = cv.type(x, y, z);
                        if (cur != null && !cur.isAir()) put(cv, x, y, z, Material.AIR);
                    }
                    put(cv, x, yF, z, volcanic(seed, x, yF, z, fld));
                }
                gy[dx][dz] = g;
                fin[dx][dz] = yF;
                hv[dx][dz] = H;
                ok[dx][dz] = true;
                field[dx][dz] = fld;
                crater[dx][dz] = inCrater;

                boolean placed = false;
                // fissures de magma sur les pentes
                if (!fld && w > 0.2 && Math.abs(vn(sr, x * 0.035, z * 0.035) - 0.5) < 0.010) {
                    put(cv, x, yF, z, Material.MAGMA_BLOCK);
                    placed = true;
                }
                // mousse grise-verte sur les bosses de lave
                if (!placed && fld && vn(sm, x * 0.12, z * 0.12) > 0.58 && hash(sm, x, 0, z) < 0.85) {
                    put(cv, x, yF, z, moss);
                    Material up = cv.type(x, yF + 1, z);
                    if (up != null && up.isAir() && hash(sm, x, 1, z) < 0.35) put(cv, x, yF + 1, z, mossCarpet);
                }
                n++;
            }
        }
        // poches de lave : seulement au fond d'une cuvette (4 voisins au moins aussi hauts), donc la lave ne peut pas couler
        for (int dx = 1; dx < 15; dx++) {
            for (int dz = 1; dz < 15; dz++) {
                if (!ok[dx][dz]) continue;
                int y = fin[dx][dz];
                if (!(ok[dx + 1][dz] && ok[dx - 1][dz] && ok[dx][dz + 1] && ok[dx][dz - 1])) continue;
                if (fin[dx + 1][dz] < y || fin[dx - 1][dz] < y || fin[dx][dz + 1] < y || fin[dx][dz - 1] < y) continue;
                int x = x0 + dx, z = z0 + dz;
                double u = hash(sr, x, 7, z);
                boolean lava = (crater[dx][dz] && u < 0.75) || (field[dx][dz] && u < 0.004);
                if (!lava) continue;
                Material above = cv.type(x, y + 1, z);
                if (above != null && above.isAir()) put(cv, x, y, z, Material.LAVA);
            }
        }
        // arbres morts tordus et flèches d'os hautes comme des montagnes
        List<int[]> bones = new ArrayList<>();
        for (int dx = 5; dx <= 10; dx++) {
            for (int dz = 5; dz <= 10; dz++) {
                if (!ok[dx][dz] || crater[dx][dz] || fin[dx][dz] < 63) continue;
                int x = x0 + dx, z = z0 + dz, y = fin[dx][dz];
                double u = hash(sr, x, 11, z);
                if (u >= 0.0012) continue;
                boolean spire = u < 0.0004;
                if (hv[dx][dz] > (spire ? 30 : 14)) continue;
                boolean near = false;
                for (int[] b : bones) if (Math.abs(b[0] - dx) < 12 && Math.abs(b[1] - dz) < 12) near = true;
                if (near) continue;
                Material ground = cv.type(x, y, z);
                if (ground == null || ground == Material.LAVA || ground == Material.MAGMA_BLOCK || ground.isAir()) continue;
                bones.add(new int[] {dx, dz});
                if (spire) boneSpire(cv, seed, x, y, z);
                else deadTree(cv, seed, x, y, z);
            }
        }
        // dépouilles de créatures : squelette humanoïde, carcasse à quatre pattes, cage thoracique géante
        if (hash(sr, x0, 77, z0) < 0.07) {
            int dx = 3 + (int) (hash(sr, x0, 78, z0) * 10), dz = 3 + (int) (hash(sr, x0, 79, z0) * 10);
            if (ok[dx][dz] && !crater[dx][dz] && hv[dx][dz] < 18 && fin[dx][dz] >= 63) {
                Material ground = cv.type(x0 + dx, fin[dx][dz], z0 + dz);
                if (ground != null && ground != Material.LAVA && ground != Material.MAGMA_BLOCK && !ground.isAir()) {
                    skeleton(cv, seed, x0 + dx, fin[dx][dz] + 1, z0 + dz);
                }
            }
        }
        // sous le volcan : beaucoup plus d'or visible dans les grottes
        if (goldMultiplier > 1) {
            for (int dx = 0; dx < 16; dx++) {
                for (int dz = 0; dz < 16; dz++) {
                    if (ok[dx][dz]) goldBoost(cv, seed, x0 + dx, z0 + dz, gy[dx][dz]);
                }
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ structures d'os

    private static final Material[] CORALS = {Material.FIRE_CORAL_BLOCK, Material.BRAIN_CORAL_BLOCK, Material.BUBBLE_CORAL_BLOCK,
            Material.TUBE_CORAL_BLOCK, Material.HORN_CORAL_BLOCK};

    private static Material coralOf(Material m) {
        if (deadCoral) {
            Material d = Material.getMaterial("DEAD_" + m.name());
            if (d != null) return d;
        }
        return m;
    }

    private static Material coral(double u) {
        return coralOf(CORALS[Math.min(CORALS.length - 1, (int) (u * CORALS.length))]);
    }

    private static Material coralMain() {
        return coralOf(Material.BRAIN_CORAL_BLOCK);
    }

    private static BlockData bone(Axis a) {
        BlockData d = Material.BONE_BLOCK.createBlockData();
        if (d instanceof Orientable o) o.setAxis(a);
        return d;
    }

    private static void putBone(Canvas cv, int x, int y, int z, Axis a) {
        Material cur = cv.type(x, y, z);
        if (cur == null || !(cur.isAir() || Blocks.replaceable(cur) || Blocks.liquid(cur))) return;
        cv.set(x, y, z, bone(a));
    }

    private static void crown(Canvas cv, long s, double cx, double cy, double cz, double r, Material c1, Material c2) {
        int R = (int) Math.ceil(r) + 1;
        for (int dx = -R; dx <= R; dx++) {
            for (int dy = -R; dy <= R; dy++) {
                for (int dz = -R; dz <= R; dz++) {
                    int bx = (int) Math.round(cx) + dx, by = (int) Math.round(cy) + dy, bz = (int) Math.round(cz) + dz;
                    double e = Math.sqrt(dx * dx + sq(dy * 1.45) + dz * dz);
                    if (e > r - (hash(s, bx, by, bz) < 0.22 ? 1.0 : 0.0)) continue;
                    Material cur = cv.type(bx, by, bz);
                    if (cur == null || !(cur.isAir() || Blocks.replaceable(cur))) continue;
                    put(cv, bx, by, bz, hash(s, bz, by, bx) < 0.72 ? c1 : c2);
                }
            }
        }
    }

    // ------------------------------------------------------------------ arbre mort

    /** Bois sec : planches brunes (pas des troncs, pour que les nettoyages d'arbres ne les prennent jamais pour un arbre). */
    private static Material timber(long s, int x, int y, int z) {
        double p = vn(s ^ 0x7B7BL, x * 0.6 + z * 0.4, y * 0.25), u = hash(s ^ 0x7C7CL, x, y, z);
        if (p < 0.3) return u < 0.8 ? Material.DARK_OAK_PLANKS : Material.PACKED_MUD;
        if (p < 0.65) return u < 0.85 ? Material.SPRUCE_PLANKS : Material.DARK_OAK_PLANKS;
        if (p < 0.9) return u < 0.85 ? Material.OAK_PLANKS : Material.SPRUCE_PLANKS;
        return u < 0.5 ? Material.PACKED_MUD : Material.OAK_PLANKS;
    }

    private static void putTimber(Canvas cv, long s, int x, int y, int z, boolean deep) {
        Material cur = cv.type(x, y, z);
        if (cur == null || cur == Material.LAVA || cur == Material.BEDROCK) return;
        if (deep ? Blocks.liquid(cur) : !(cur.isAir() || Blocks.replaceable(cur))) return;
        put(cv, x, y, z, timber(s, x, y, z));
    }

    private static void ball(Canvas cv, long s, double cx, double cy, double cz, double rr, boolean deep) {
        int R = (int) Math.ceil(rr);
        int bx = (int) Math.round(cx), by = (int) Math.round(cy), bz = (int) Math.round(cz);
        if (rr < 1.0) {
            putTimber(cv, s, bx, by, bz, deep);
            return;
        }
        for (int dx = -R; dx <= R; dx++) {
            for (int dy = -R; dy <= R; dy++) {
                for (int dz = -R; dz <= R; dz++) {
                    if (dx * dx + dy * dy + dz * dz <= rr * rr + 0.2) putTimber(cv, s, bx + dx, by + dy, bz + dz, deep);
                }
            }
        }
    }

    private static void twig(Canvas cv, long s, int x, int y, int z) {
        Material cur = cv.type(x, y, z);
        if (cur == null || !cur.isAir()) return;
        double u = hash(s, x, y, z);
        put(cv, x, y, z, u < 0.5 ? Material.OAK_FENCE : (u < 0.8 ? Material.SPRUCE_FENCE : Material.DARK_OAK_FENCE));
    }

    /** Branche tordue qui s'effile, avec des fourches et des épines de bois mort vers le haut et vers le bas. */
    private static void branch(Canvas cv, long s, double sx, double sy, double sz, double a, double e0, double len, double rad, int depth) {
        double px = sx, py = sy, pz = sz, e = e0;
        double ph = hash(s, (int) len, depth, 7) * 6.28;
        int steps = (int) len;
        for (int step = 0; step < steps; step++) {
            double t = step / len;
            a += (hash(s, step, depth, (int) sx) - 0.5) * 0.55;
            e = Math.max(-0.5, Math.min(1.3, e0 * (1 - t * 0.9) + Math.sin(step * 0.35 + ph) * 0.45));
            px += Math.cos(a) * Math.cos(e);
            py += Math.sin(e);
            pz += Math.sin(a) * Math.cos(e);
            double rr = Math.max(0.5, rad * (1 - t * 0.85));
            ball(cv, s, px, py, pz, rr, false);
            if (rr < 1.3) {
                double u = hash(s ^ 0x55L, (int) Math.round(px) + step, (int) Math.round(py), (int) Math.round(pz));
                int bx = (int) Math.round(px), by = (int) Math.round(py), bz = (int) Math.round(pz);
                if (u < 0.30) {
                    int L = 1 + (int) (hash(s ^ 0x66L, bx, by, bz) * 3);
                    for (int j = 1; j <= L; j++) twig(cv, s, bx, by + j, bz);
                } else if (u < 0.55) {
                    int L = 1 + (int) (hash(s ^ 0x77L, bx, by, bz) * 4);
                    for (int j = 1; j <= L; j++) twig(cv, s, bx, by - j, bz);
                }
            }
            if (depth < 2 && (step == (int) (len * 0.35) || step == (int) (len * 0.62)) && hash(s, step, depth, 99) < 0.8) {
                double side = hash(s, step, depth, 98) < 0.5 ? -1 : 1;
                branch(cv, s + step * 131L, px, py, pz, a + side * (0.6 + hash(s, step, depth, 97) * 0.7),
                        e0 + (hash(s, step, depth, 96) - 0.3) * 0.5, len * 0.6, rad * 0.65, depth + 1);
            }
        }
    }

    /** Arbre mort sans feuilles : tronc noueux tordu qui s'évase en racines, grosses branches tortueuses, épines de bois. y = sol. */
    private static void deadTree(Canvas cv, long seed, int x, int y, int z) {
        long s = seed ^ 0xDEADL;
        boolean mega = hash(s, x, 1, z) < 0.2;
        int H = mega ? 38 + (int) (hash(s, x, 2, z) * 16) : 26 + (int) (hash(s, x, 3, z) * 12);
        double r0 = mega ? 4.2 : 3.0;
        int Ht = (int) (H * 0.62);
        double ph1 = hash(s, x, 4, z) * 6.28, ph2 = hash(s, x, 5, z) * 6.28, amp = mega ? 4.5 : 3.2;
        double[] tx = new double[Ht + 1], tz = new double[Ht + 1];
        double rTop = 1.3;
        for (int i = 0; i <= Ht; i++) {
            double t = i / (double) Ht;
            tx[i] = x + amp * Math.sin(t * 3.2 + ph1) * t;
            tz[i] = z + amp * Math.sin(t * 2.6 + ph2) * t;
            double rr = Math.max(1.3, r0 * (1 - t * 0.62));
            if (i < 6) rr += (6 - i) * 0.55;
            rTop = rr;
            int R = (int) Math.ceil(rr);
            int cx = (int) Math.round(tx[i]), cz = (int) Math.round(tz[i]);
            for (int dx = -R; dx <= R; dx++) {
                for (int dz = -R; dz <= R; dz++) {
                    double d2 = dx * dx + dz * dz;
                    if (d2 > rr * rr + 0.3) continue;
                    if (d2 > (rr - 1) * (rr - 1) && hash(s, cx + dx, y + i, cz + dz) < 0.15) continue;
                    putTimber(cv, s, cx + dx, y + 1 + i, cz + dz, false);
                }
            }
        }
        double topy = y + 1 + Ht;
        int nLimb = 3 + (mega ? 2 : 0);
        for (int k = 0; k < nLimb; k++) {
            double a = hash(s, x, 10 + k, z) * 6.28, e0 = 0.9 + (hash(s, x, 20 + k, z) - 0.5) * 0.5;
            branch(cv, s + k, tx[Ht], topy, tz[Ht], a, e0, (mega ? 30 : 20) + hash(s, x, 30 + k, z) * 10, Math.max(1.5, rTop * 1.15), 0);
        }
        int nSide = 4 + (mega ? 4 : 2);
        for (int k = 0; k < nSide; k++) {
            int i0 = (int) (Ht * (0.35 + 0.5 * hash(s, x, 40 + k, z)));
            double a = hash(s, x, 50 + k, z) * 6.28, e0 = 0.35 + hash(s, x, 60 + k, z) * 0.4;
            branch(cv, s + 77 + k, tx[i0], y + 1 + i0, tz[i0], a, e0, 11 + hash(s, x, 70 + k, z) * 10, Math.max(1.2, r0 * 0.6), 0);
        }
        // grosses racines qui s'étalent en surface puis s'enfoncent
        for (int k = 0; k < 8; k++) {
            double a = k * 0.785 + hash(s, x, 80 + k, z) * 0.5;
            int len = 6 + (int) (hash(s, x, 90 + k, z) * 6) + (mega ? 4 : 0);
            for (int step = 0; step <= len; step++) {
                double dist = r0 * 0.8 + step;
                int py = y + 1 - (step > len * 0.4 ? (int) ((step - len * 0.4) * 0.6) : 0) + (step < 2 ? 1 : 0);
                double rad = Math.max(0.7, 1.8 * (1 - step / (double) len) + 0.5);
                ball(cv, s, x + Math.cos(a) * dist, py, z + Math.sin(a) * dist, rad, py <= y);
            }
        }
        // racines souterraines
        int nr = 6 + (mega ? 3 : 0);
        for (int k = 0; k < nr; k++) {
            deepRoot(cv, s + 500 + k, x, y, z, k * 6.2832 / nr + (hash(s, x, 120 + k, z) - 0.5) * 0.5,
                    (mega ? 20 : 12) + hash(s, x, 130 + k, z) * 8, mega ? 2.1 : 1.5, 0);
        }
        // débris au pied
        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d < r0 + 2 || d > r0 + 9 || hash(s ^ 0x99L, x + dx, 0, z + dz) >= 0.05) continue;
                Material below = cv.type(x + dx, y, z + dz);
                Material at = cv.type(x + dx, y + 1, z + dz);
                if (below == null || below.isAir() || Blocks.liquid(below) || at == null || !(at.isAir() || Blocks.replaceable(at))) continue;
                put(cv, x + dx, y + 1, z + dz, hash(s ^ 0xAAL, x + dx, 1, z + dz) < 0.5 ? Material.OAK_SLAB : timber(s, x + dx, y + 1, z + dz));
            }
        }
    }

    /** Racine souterraine : plonge dans la roche en descendant et se ramifie. */
    private static void deepRoot(Canvas cv, long s, int sx, int sy, int sz, double a, double len, double rad0, int level) {
        double cx = sx, cz = sz, cy = sy;
        int steps = (int) len;
        for (int step = 0; step < steps; step++) {
            double t = step / len;
            cx += Math.cos(a);
            cz += Math.sin(a);
            cy -= 0.35 + 0.6 * t;
            a += (hash(s, step, level, sx) - 0.5) * 0.4;
            ball(cv, s, cx, cy, cz, Math.max(0.6, rad0 * (1 - t * 0.75)), true);
            if (level < 2 && (step == (int) (len * 0.4) || step == (int) (len * 0.65)) && hash(s, step, 9, sz) < 0.85) {
                double side = hash(s, step, 10, sz) < 0.5 ? -0.9 : 0.9;
                deepRoot(cv, s + step * 31L, (int) Math.round(cx), (int) Math.round(cy), (int) Math.round(cz), a + side, len * 0.55, rad0 * 0.65, level + 1);
            }
        }
    }

    // ------------------------------------------------------------------ dépouilles

    private static void bp(Canvas cv, int xc, int y0, int zc, int rot, int lx, int ly, int lz, Axis ax) {
        int rx, rz;
        switch (rot) {
            case 1 -> { rx = -lz; rz = lx; }
            case 2 -> { rx = -lx; rz = -lz; }
            case 3 -> { rx = lz; rz = -lx; }
            default -> { rx = lx; rz = lz; }
        }
        if ((rot & 1) == 1 && ax != Axis.Y) ax = ax == Axis.X ? Axis.Z : Axis.X;
        int x = xc + rx, y = y0 + ly, z = zc + rz;
        Material cur = cv.type(x, y, z);
        if (cur == null || !(cur.isAir() || Blocks.replaceable(cur))) return;
        cv.set(x, y, z, bone(ax));
    }

    private static void skull(Canvas cv, int xc, int y0, int zc, int rot, int lx, int ly, int lz, boolean wither) {
        int rx, rz;
        switch (rot) {
            case 1 -> { rx = -lz; rz = lx; }
            case 2 -> { rx = -lx; rz = -lz; }
            case 3 -> { rx = lz; rz = -lx; }
            default -> { rx = lx; rz = lz; }
        }
        Material cur = cv.type(xc + rx, y0 + ly, zc + rz);
        if (cur == null || !(cur.isAir() || Blocks.replaceable(cur))) return;
        put(cv, xc + rx, y0 + ly, zc + rz, wither ? Material.WITHER_SKELETON_SKULL : Material.SKELETON_SKULL);
    }

    /** Squelette humanoïde, carcasse à quatre pattes ou cage thoracique géante, couchés sur le sol. y0 = premier bloc libre. */
    private static void skeleton(Canvas cv, long seed, int xc, int y0, int zc) {
        long s = seed ^ 0x5CE1L;
        int rot = (int) (hash(s, xc, 1, zc) * 4);
        double kind = hash(s, xc, 2, zc);
        if (kind < 0.45) {
            // humanoïde sur le dos, tête à l'avant
            skull(cv, xc, y0, zc, rot, 0, 0, 0, hash(s, xc, 3, zc) < 0.15);
            for (int lx = 1; lx <= 6; lx++) bp(cv, xc, y0, zc, rot, lx, 0, 0, Axis.X);
            for (int lx : new int[] {2, 3, 5, 6}) {
                for (int side : new int[] {-1, 1}) {
                    bp(cv, xc, y0, zc, rot, lx, 0, side, Axis.Y);
                    bp(cv, xc, y0, zc, rot, lx, 1, side, Axis.Y);
                }
                bp(cv, xc, y0, zc, rot, lx, 2, 0, Axis.Z);
            }
            for (int lz = -1; lz <= 1; lz++) bp(cv, xc, y0, zc, rot, 7, 0, lz, Axis.Z);
            for (int side : new int[] {-1, 1}) {
                for (int lx = 8; lx <= 11; lx++) bp(cv, xc, y0, zc, rot, lx, 0, side, Axis.X);
                bp(cv, xc, y0, zc, rot, 12, 0, side * 2, Axis.X);
                bp(cv, xc, y0, zc, rot, 13, 0, side * 2, Axis.X);
                bp(cv, xc, y0, zc, rot, 1, 0, side * 2, Axis.Z);
                bp(cv, xc, y0, zc, rot, 0, 0, side * 3, Axis.Z);
                bp(cv, xc, y0, zc, rot, -1, 0, side * 4, Axis.X);
            }
        } else if (kind < 0.8) {
            // carcasse à quatre pattes (vache, cheval...) : crâne cornu, grande cage, pattes écartées, queue
            skull(cv, xc, y0, zc, rot, 0, 0, 0, false);
            for (int side : new int[] {-1, 1}) {
                bp(cv, xc, y0, zc, rot, 0, 1, side, Axis.Y);
                bp(cv, xc, y0, zc, rot, 0, 2, side * 2, Axis.Y);
            }
            for (int lx = 1; lx <= 9; lx++) bp(cv, xc, y0, zc, rot, lx, 0, 0, Axis.X);
            for (int lx = 2; lx <= 7; lx++) {
                for (int side : new int[] {-1, 1}) {
                    bp(cv, xc, y0, zc, rot, lx, 0, side * 2, Axis.Y);
                    bp(cv, xc, y0, zc, rot, lx, 1, side * 2, Axis.Y);
                    bp(cv, xc, y0, zc, rot, lx, 2, side, Axis.Y);
                }
                bp(cv, xc, y0, zc, rot, lx, 3, 0, Axis.Z);
            }
            for (int lx : new int[] {2, 8}) {
                for (int side : new int[] {-1, 1}) {
                    bp(cv, xc, y0, zc, rot, lx, 0, side * 3, Axis.Z);
                    bp(cv, xc, y0, zc, rot, lx, 0, side * 4, Axis.Z);
                    bp(cv, xc, y0, zc, rot, lx + 1, 0, side * 5, Axis.X);
                }
            }
            for (int lx = 10; lx <= 12; lx++) bp(cv, xc, y0, zc, rot, lx, 0, 0, Axis.X);
        } else {
            // cage thoracique géante d'une grande bête, avec son crâne
            for (int lx = -1; lx <= 14; lx++) bp(cv, xc, y0, zc, rot, lx, 0, 0, Axis.X);
            for (int lx = 2; lx <= 12; lx += 2) {
                for (int k = 0; k <= 10; k++) {
                    double th = Math.PI * k / 10.0;
                    int lz = (int) Math.round(5 * Math.cos(th)), ly = (int) Math.round(5.5 * Math.sin(th));
                    bp(cv, xc, y0, zc, rot, lx, ly, lz, Axis.Y);
                }
            }
            for (int lx = -6; lx <= -2; lx++) {
                for (int ly = 0; ly <= 3; ly++) {
                    for (int lz = -2; lz <= 2; lz++) {
                        boolean eye = lx == -6 && ly >= 1 && ly <= 2 && Math.abs(lz) == 1;
                        boolean teeth = ly == 0 && lx == -6 && lz % 2 == 0;
                        if (eye || teeth) continue;
                        bp(cv, xc, y0, zc, rot, lx, ly, lz, Axis.Y);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ or dans les grottes

    private static boolean host(Material m) {
        return m == Material.STONE || m == Material.ANDESITE || m == Material.DIORITE || m == Material.GRANITE
                || m == Material.TUFF || m == Material.DEEPSLATE;
    }

    /** Plus de filons d'or visibles sur les parois des grottes sous la colonne (x, z). g = sol. */
    private static void goldBoost(Canvas cv, long seed, int x, int z, int g) {
        long s = seed ^ 0x601DL;
        double p = 0.004 * (goldMultiplier - 1);
        int yHi = Math.min(g - 4, 48);
        int[][] nb = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int y = Math.max(cv.minY() + 6, -58); y <= yHi; y++) {
            Material m = cv.type(x, y, z);
            if (m == null || !m.isAir()) continue;
            for (int[] d : nb) {
                int nx = x + d[0], ny = y + d[1], nz = z + d[2];
                Material h = cv.type(nx, ny, nz);
                if (h == null || !host(h) || hash(s, nx, ny, nz) >= p) continue;
                Material ore = (h == Material.DEEPSLATE || ny < 0) ? Material.DEEPSLATE_GOLD_ORE : Material.GOLD_ORE;
                put(cv, nx, ny, nz, ore);
                // filon : quelques blocs voisins
                for (int k = 0; k < 2; k++) {
                    int[] e = nb[(int) (hash(s, nx, ny + k, nz) * 6)];
                    Material h2 = cv.type(nx + e[0], ny + e[1], nz + e[2]);
                    if (h2 != null && host(h2) && hash(s ^ 0x3L, nx + k, ny, nz) < 0.7) put(cv, nx + e[0], ny + e[1], nz + e[2], ore);
                }
            }
        }
    }

    /** Flèche d'os : montagne pleine (pas de caverne), très haute, qui s'affine jusqu'à la pointe. y = sol. */
    private static void boneSpire(Canvas cv, long seed, int x, int y, int z) {
        long s = seed ^ 0x5B1EL;
        int h = 36 + (int) (hash(s, x, 1, z) * 34);
        double r0 = 5.5 + hash(s, x, 2, z) * 3.5;
        double ang = hash(s, x, 3, z) * 6.28, lean = 4 * hash(s, x, 4, z);
        for (int i = -3; i < h; i++) {
            double t = Math.max(0, i) / (double) h;
            int cx = x + (int) Math.round(Math.cos(ang) * lean * t * t);
            int cz = z + (int) Math.round(Math.sin(ang) * lean * t * t);
            double rr = r0 * Math.pow(1 - t, 1.35);
            int R = (int) Math.ceil(rr) + 1;
            for (int dx = -R; dx <= R; dx++) {
                for (int dz = -R; dz <= R; dz++) {
                    double d = Math.sqrt(dx * dx + dz * dz);
                    double jag = (vn(s, (cx + dx) * 0.35 + i * 0.11, (cz + dz) * 0.35) - 0.5) * 2.2;
                    if (d > rr + jag && !(dx == 0 && dz == 0 && rr > 0.2)) continue;
                    if (d > rr + jag) continue;
                    int by = y + 1 + i;
                    Material cur = cv.type(cx + dx, by, cz + dz);
                    if (cur == null || cur.isAir() || Blocks.replaceable(cur) || Blocks.liquid(cur) || i < 0) {
                        cv.set(cx + dx, by, cz + dz, bone(Axis.Y));
                    }
                }
            }
        }
        // nid de corail mort tout en haut
        if (hash(s, x, 5, z) < 0.6) {
            int cx = x + (int) Math.round(Math.cos(ang) * lean), cz = z + (int) Math.round(Math.sin(ang) * lean);
            crown(cv, s, cx, y + 1 + h, cz, 2.6, coralMain(), coral(hash(s, x, 6, z)));
        }
    }
}
