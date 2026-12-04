package fr.arbres;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Biome;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Biomes rares : canyons de grès, terrasses calcaires, montagnes volcaniques, montagnes karstiques.
 *
 * Principe : le plugin ne peut pas créer de vrais biomes sans datapack, alors on remodèle le terrain des NOUVEAUX chunks.
 * Les zones sont placées par une grille (une zone possible par "cellule", avec une probabilité) et chaque colonne de blocs
 * est calculée uniquement à partir de ses coordonnées : les chunks voisins se raccordent donc sans coupure.
 */
final class BiomeGen {
    private BiomeGen() {}

    private static final int NONE = Integer.MIN_VALUE;

    // ------------------------------------------------------------------ configuration

    static final class Kind {
        final String name;
        final long salt;
        boolean on = true;
        double chance;
        int radius;
        int cell;
        List<String> allow;
        List<String> exclude;

        Kind(String name, long salt, double chance, int radius, int cell, List<String> allow, List<String> exclude) {
            this.name = name;
            this.salt = salt;
            this.chance = chance;
            this.radius = radius;
            this.cell = cell;
            this.allow = allow;
            this.exclude = exclude;
        }

        boolean allows(String biome) {
            for (String e : exclude) if (biome.contains(e)) return false;
            if (allow.isEmpty()) return true;
            for (String a : allow) if (biome.contains(a)) return true;
            return false;
        }
    }

    static volatile boolean enabled = true;
    static volatile boolean setBiomes = true;
    static volatile int terraceBaseY = 70;
    static volatile int terraceHeight = 24;
    static volatile int karstTopY = 135;

    static final Kind CANYON = new Kind("canyon", 0x1A2B3C4DL, 0.45, 150, 1024,
            List.of("desert", "badlands", "savanna", "plains"),
            List.of("ocean", "river", "beach", "mushroom", "snowy", "frozen", "ice", "swamp", "jungle"));
    static final Kind TERRACE = new Kind("terraces", 0x2B3C4D5EL, 0.40, 130, 1024,
            List.of(),
            List.of("ocean", "river", "beach", "mushroom", "snowy", "frozen", "ice", "peaks", "slopes", "grove",
                    "jagged", "windswept", "meadow", "badlands", "swamp", "mangrove", "jungle", "deep"));
    static final Kind VOLCANO = new Kind("volcano", 0x3C4D5E6FL, 0.40, 190, 1280,
            List.of(),
            List.of("ocean", "river", "beach", "mushroom", "swamp", "mangrove", "jungle", "desert", "deep"));
    static final Kind KARST = new Kind("karst", 0x4D5E6F70L, 0.40, 150, 1024,
            List.of("forest", "jungle", "bamboo", "taiga", "plains", "cherry"),
            List.of("ocean", "river", "beach", "mushroom", "snowy", "frozen", "ice"));
    private static final Kind[] KINDS = {CANYON, TERRACE, VOLCANO, KARST};

    static void load(FileConfiguration c) {
        enabled = c.getBoolean("rare-biomes.enabled", true);
        setBiomes = c.getBoolean("rare-biomes.set-biomes", true);
        terraceBaseY = c.getInt("rare-biomes.terraces.base-y", 70);
        terraceHeight = Math.max(8, Math.min(48, c.getInt("rare-biomes.terraces.height", 24)));
        karstTopY = c.getInt("rare-biomes.karst.top-y", 135);
        for (Kind k : KINDS) {
            String p = "rare-biomes." + k.name + ".";
            k.on = c.getBoolean(p + "enabled", true);
            k.chance = c.getDouble(p + "chance", k.chance);
            k.radius = Math.max(40, Math.min(400, c.getInt(p + "radius", k.radius)));
            int cell = c.getInt(p + "cell-size", k.cell);
            // la zone doit tenir dans sa cellule, et la cellule est un multiple de 16 (un chunk n'a qu'une cellule)
            cell = Math.max(cell, (int) (k.radius * 6.5));
            k.cell = (cell / 16) * 16;
            List<String> a = c.getStringList(p + "biomes");
            if (!a.isEmpty()) k.allow = a;
            List<String> e = c.getStringList(p + "exclude");
            if (!e.isEmpty()) k.exclude = e;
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

    /** Retire arbres et plantes dans la colonne (le reste n'est pas touché). */
    private static void clearAbove(Canvas cv, int x, int z, int from, int to) {
        int hi = Math.min(to, cv.maxY() - 1);
        for (int y = from; y <= hi; y++) {
            Material m = cv.type(x, y, z);
            if (m == null) return;
            if (m.isAir()) continue;
            if (Blocks.leaf(m) || Blocks.anyLog(m) || Blocks.replaceable(m)) put(cv, x, y, z, Material.AIR);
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
            double dx = x - cx, dz = z - cz;
            double warp = (fbm(k.salt, x * 0.011, z * 0.011, 2) - 0.5) * 0.7 + (vn(k.salt + 5, x * 0.045, z * 0.045) - 0.5) * 0.2;
            warp = Math.max(-0.35, Math.min(0.35, warp));
            double d = Math.sqrt(dx * dx + dz * dz) / (rad * (1 + warp));
            return Math.max(0, 1 - d);
        }
    }

    private static Zone zoneOf(Kind k, long seed, int x, int z) {
        int gx = Math.floorDiv(x, k.cell), gz = Math.floorDiv(z, k.cell);
        long s = seed ^ k.salt;
        if (hash(s, gx, 0, gz) >= k.chance) return null;
        double cx = gx * (double) k.cell + k.cell * (0.28 + 0.44 * hash(s, gx, 1, gz));
        double cz = gz * (double) k.cell + k.cell * (0.28 + 0.44 * hash(s, gx, 2, gz));
        double rad = k.radius * (0.75 + 0.55 * hash(s, gx, 3, gz));
        return new Zone(k, cx, cz, rad);
    }

    /** Génère (éventuellement) un biome rare dans ce chunk. Retourne le nombre de colonnes modifiées. */
    static int generate(Canvas cv, int cx, int cz, long seed) {
        if (!enabled) return 0;
        int x0 = cx * 16, z0 = cz * 16;
        Zone best = null;
        double bestD = 9;
        for (Kind k : KINDS) {
            if (!k.on || k.chance <= 0) continue;
            Zone z = zoneOf(k, seed, x0, z0);
            if (z == null) continue;
            double d = Math.sqrt(sq(x0 + 8 - z.cx) + sq(z0 + 8 - z.cz));
            double rel = d / (z.rad * 1.4 + 16);
            if (rel > 1) continue;
            if (rel < bestD) {
                bestD = rel;
                best = z;
            }
        }
        if (best == null) return 0;
        if (best.k == CANYON) return canyon(cv, best, seed, x0, z0);
        if (best.k == TERRACE) return terraces(cv, best, seed, x0, z0);
        if (best.k == VOLCANO) return volcano(cv, best, seed, x0, z0);
        return karst(cv, best, seed, x0, z0);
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
        int i = (int) Math.floor((y + wob) / 2.4);
        return BANDS[Math.floorMod(i, BANDS.length)];
    }

    private static int canyon(Canvas cv, Zone zn, long seed, int x0, int z0) {
        Kind k = zn.k;
        long sf = seed ^ 0x5A17L, sf2 = seed ^ 0x1357L, sw = seed ^ 0x77C1L, sd = seed ^ 0x3D3DL;
        long sp = seed ^ 0x9911L, sb = seed ^ 0x4B4BL, st = seed ^ 0x2468L, sm = seed ^ 0x6E6EL;
        int n = 0;
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = x0 + dx, z = z0 + dz;
                double w = zn.w(x, z);
                if (w <= 0.01) continue;
                int s = top(cv, x, z, false);
                if (s == NONE) continue;
                if (!k.allows(cv.biome(x, s, z))) continue;

                double ramp = smooth(Math.min(1, w * 2.2));
                // la ligne f = 0 dessine les couloirs sinueux ; plus f est proche de 0, plus on est au centre du couloir
                double f = (fbm(sf, x * 0.016, z * 0.016, 2) - 0.5) * 2.0 + (vn(sf2, x * 0.04, z * 0.04) - 0.5) * 0.5;
                double af = Math.abs(f);
                double t = (0.06 + 0.24 * Math.pow(vn(sw, x * 0.02, z * 0.02), 1.3)) * ramp;
                double depthMax = 24 + 18 * vn(sd, x * 0.01, z * 0.01);
                int depth = (int) Math.round(depthMax * ramp);
                int floorY = s - depth;
                double phase = 6.0 * vn(sp, x * 0.03, z * 0.03);
                boolean near = af < t * 1.45 + 0.004;
                int paintTo = Math.max(cv.minY(), near ? floorY - 3 : s - 3);
                boolean dither = w < 0.45;
                boolean slotFloor = depth > 2 && af < t * g(floorY + 1, s, depthMax, phase);

                clearAbove(cv, x, z, s + 1, s + 40);
                for (int y = s; y >= paintTo; y--) {
                    Material cur = cv.type(x, y, z);
                    if (cur == null || Blocks.liquid(cur)) continue;
                    boolean carve = depth > 2 && y > floorY && af < t * g(y, s, depthMax, phase);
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
        Kind k = zn.k;
        long st = seed ^ 0x7777L, sj = seed ^ 0x8888L;
        int base = terraceBaseY;
        int n = 0;
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = x0 + dx, z = z0 + dz;
                double w = zn.w(x, z);
                if (w <= 0.01) continue;
                int g = top(cv, x, z, true);
                if (g == NONE) continue;
                if (!k.allows(cv.biome(x, g, z))) continue;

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
                }
                n++;
            }
        }
        return n;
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
        Kind k = zn.k;
        long sh = seed ^ 0x3131L, sc = seed ^ 0x4242L, sl = seed ^ 0x5353L, sm = seed ^ 0x6464L, sr = seed ^ 0x7575L;
        Material moss = mat("PALE_MOSS_BLOCK", Material.MOSS_BLOCK);
        Material mossCarpet = mat("PALE_MOSS_CARPET", Material.MOSS_CARPET);
        int[][] gy = new int[16][16], fin = new int[16][16];
        boolean[][] ok = new boolean[16][16], field = new boolean[16][16], crater = new boolean[16][16];
        int n = 0;
        double Rc = zn.rad * 0.62, rc = zn.rad * 0.12;
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = x0 + dx, z = z0 + dz;
                double w = zn.w(x, z);
                if (w <= 0.01) continue;
                int g = top(cv, x, z, false);
                if (g == NONE) continue;
                if (!k.allows(cv.biome(x, g, z))) continue;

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
                int yF = g + (int) Math.round(H + lump);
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
                    if (hash(sm, x, 1, z) < 0.35) put(cv, x, yF + 1, z, mossCarpet);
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
        return n;
    }

    // ------------------------------------------------------------------ montagnes karstiques

    private static final int CELL = 13;

    private record Pillar(double cx, double cz, double r, int top, double ph, boolean crown, double rb, int wood) {}

    private static final Pillar NO_PILLAR = new Pillar(0, 0, 0, 0, 0, false, 0, 0);

    private static Pillar pillarAt(Zone zn, long seed, int gx, int gz, int topBase) {
        long s = seed ^ 0xABCDL;
        double h = hash(s, gx, 0, gz);
        double cx = gx * (double) CELL + 1.5 + (CELL - 3) * hash(s, gx, 1, gz);
        double cz = gz * (double) CELL + 1.5 + (CELL - 3) * hash(s, gx, 2, gz);
        double wc = zn.w((int) cx, (int) cz);
        if (wc <= 0.04 || h > 0.72 * Math.min(1.0, wc * 4)) return NO_PILLAR;
        double hgt = ((topBase - 66) + (hash(s, gx, 4, gz) - 0.5) * 46) * Math.min(1.0, wc * 2.6);
        if (hgt < 8) return NO_PILLAR;
        double r = 3.2 + 4.6 * Math.pow(hash(s, gx, 3, gz), 1.2);
        boolean crown = hash(s, gx, 5, gz) > 0.2;
        double rb = 2.4 + 2.2 * hash(s, gx, 6, gz);
        int wood = hash(s, gx, 7, gz) < 0.55 ? 0 : 1;
        return new Pillar(cx, cz, r, 66 + (int) hgt, hash(s, gx, 8, gz) * 6.28, crown, rb, wood);
    }

    private static double radiusAt(Pillar p, int y, int floor) {
        double rr = p.r * (0.95 + 0.10 * Math.sin(y * 0.085 + p.ph));
        int fromTop = p.top - y;
        if (fromTop < 6) rr *= Math.sqrt(Math.max(0.05, 1 - sq((6.0 - fromTop) / 6.0) * 0.85));
        int up = y - floor;
        if (up < 10) rr *= 1 + 0.5 * (10 - up) / 10.0;
        return rr;
    }

    private static Material rock(long seed, int x, int y, int z) {
        double p = vn(seed ^ 0xAB01L, x * 0.55 + z * 0.35, y * 0.045);
        double u = hash(seed ^ 0xCD02L, x, y, z);
        if (p < 0.28) return u < 0.65 ? Material.ANDESITE : Material.STONE;
        if (p < 0.52) return u < 0.70 ? Material.STONE : Material.TUFF;
        if (p < 0.76) return u < 0.55 ? Material.GRANITE : (u < 0.80 ? Material.SANDSTONE : Material.STONE);
        return u < 0.50 ? Material.SANDSTONE : (u < 0.80 ? Material.ANDESITE : Material.COBBLESTONE);
    }

    private static int karst(Canvas cv, Zone zn, long seed, int x0, int z0) {
        Kind k = zn.k;
        long sv = seed ^ 0x1D1DL, sw = seed ^ 0x2E2EL, sm = seed ^ 0x3F3FL, sp = seed ^ 0x4A4AL;
        int topBase = karstTopY;
        Map<Long, Pillar> cache = new HashMap<>();
        int n = 0;
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = x0 + dx, z = z0 + dz;
                double w = zn.w(x, z);
                if (w <= 0.01) continue;
                int s = top(cv, x, z, false);
                if (s == NONE) continue;
                if (!k.allows(cv.biome(x, s, z))) continue;

                double ramp = smooth(Math.min(1, w * 2.5));
                int floor = s - (int) Math.round(10 * ramp * (0.6 + 0.4 * vn(sv, x * 0.02, z * 0.02)));
                int gx = Math.floorDiv(x, CELL), gz = Math.floorDiv(z, CELL);
                Pillar[] near = new Pillar[9];
                int np = 0, maxTop = s;
                for (int a = -1; a <= 1; a++) {
                    for (int b = -1; b <= 1; b++) {
                        long key = ((long) (gx + a) << 32) ^ ((gz + b) & 0xffffffffL);
                        Pillar p = cache.get(key);
                        if (p == null) {
                            p = pillarAt(zn, seed, gx + a, gz + b, topBase);
                            cache.put(key, p);
                        }
                        if (p == NO_PILLAR) continue;
                        if (sq(x + 0.5 - p.cx) + sq(z + 0.5 - p.cz) > sq(p.r * 1.35 + 3)) continue;
                        near[np++] = p;
                        maxTop = Math.max(maxTop, p.top);
                    }
                }
                double wob = (vn(sw, x * 0.22, z * 0.22) - 0.5) * 1.8;
                int yMax = Math.min(cv.maxY() - 1, Math.max(s, maxTop));
                int len = yMax - floor + 1;
                clearAbove(cv, x, z, s + 1, Math.min(cv.maxY() - 1, s + 45));

                Pillar[] owner = new Pillar[len];
                boolean[] shell = new boolean[len];
                int topIdx = -1;
                for (int y = floor + 1; y <= yMax; y++) {
                    int i = y - floor;
                    double bestGap = 1e9;
                    for (int q = 0; q < np; q++) {
                        Pillar p = near[q];
                        if (y > p.top) continue;
                        double d = Math.sqrt(sq(x + 0.5 - p.cx) + sq(z + 0.5 - p.cz)) + wob;
                        double rad = radiusAt(p, y, floor);
                        if (d < rad && d - rad < bestGap) {
                            bestGap = d - rad;
                            owner[i] = p;
                            shell[i] = d > rad - 1.6;
                        }
                    }
                    if (owner[i] != null) topIdx = i;
                }
                for (int y = floor + 1; y <= yMax; y++) {
                    int i = y - floor;
                    Pillar p = owner[i];
                    if (p == null) {
                        if (y <= s) {
                            Material cur = cv.type(x, y, z);
                            if (cur != null && !cur.isAir()) put(cv, x, y, z, Material.AIR);
                        }
                        continue;
                    }
                    if (i == topIdx) {
                        put(cv, x, y, z, Material.GRASS_BLOCK);
                    } else if (i >= topIdx - 2) {
                        put(cv, x, y, z, Material.DIRT);
                    } else if (shell[i] && y >= p.top - 34 && vn(sm, x * 0.18 + z * 0.13, y * 0.16) > 0.52) {
                        double u = hash(sm, x, y, z);
                        putLeaf(cv, x, y, z, p.wood == 0 ? (u < 0.6 ? Material.SPRUCE_LEAVES : Material.AZALEA_LEAVES)
                                : (u < 0.7 ? Material.OAK_LEAVES : Material.FLOWERING_AZALEA_LEAVES));
                    } else if (shell[i] && y >= p.top - 34 && hash(sm, x, y, z) < 0.25) {
                        put(cv, x, y, z, Material.MOSS_BLOCK);
                    } else {
                        put(cv, x, y, z, rock(seed, x, y, z));
                    }
                }
                // sol de la vallée : forêt humide
                boolean pillarOnFloor = owner.length > 1 && owner[1] != null;
                if (!pillarOnFloor && ramp > 0.15) {
                    boolean mossy = vn(sm, x * 0.1, z * 0.1) > 0.6;
                    put(cv, x, floor, z, mossy ? Material.MOSS_BLOCK : Material.GRASS_BLOCK);
                    for (int y = floor - 1; y >= floor - 2; y--) {
                        Material cur = cv.type(x, y, z);
                        if (cur != null && !cur.isAir() && !Blocks.liquid(cur)) put(cv, x, y, z, Material.DIRT);
                    }
                    Material above = cv.type(x, floor + 1, z);
                    if (above != null && above.isAir()) {
                        double u = hash(sp, x, floor, z);
                        if (u < 0.10) put(cv, x, floor + 1, z, Material.SHORT_GRASS);
                        else if (u < 0.16) put(cv, x, floor + 1, z, Material.FERN);
                        else if (mossy && u < 0.30) put(cv, x, floor + 1, z, Material.MOSS_CARPET);
                    }
                }
                // petites couronnes (pins et chênes) au sommet des piliers
                for (int q = 0; q < np; q++) {
                    Pillar p = near[q];
                    if (!p.crown) continue;
                    double ddx = x + 0.5 - p.cx, ddz = z + 0.5 - p.cz;
                    Material log = p.wood == 0 ? Material.SPRUCE_LOG : Material.OAK_LOG;
                    Material leaf = p.wood == 0 ? Material.SPRUCE_LEAVES : Material.OAK_LEAVES;
                    for (int y = p.top + 1; y <= p.top + 7 && y < cv.maxY(); y++) {
                        Material cur = cv.type(x, y, z);
                        if (cur == null || !cur.isAir()) continue;
                        if (ddx * ddx + ddz * ddz < 1.0 && y <= p.top + 3) {
                            put(cv, x, y, z, log);
                            continue;
                        }
                        double e = Math.sqrt(ddx * ddx + ddz * ddz + sq((y - (p.top + 3.2)) * 1.5));
                        double cut = hash(sp, x, y, z) < 0.2 ? 0.7 : 0.0;
                        if (e < p.rb - cut) putLeaf(cv, x, y, z, leaf);
                    }
                }
                n++;
            }
        }
        return n;
    }
}
