package fr.arbres;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.generator.LimitedRegion;

/** Surface sur laquelle on construit : la génération d'un chunk (LimitedRegion) ou le monde déjà chargé. */
interface Canvas {
    /** Type du bloc, ou null si on ne peut pas y toucher (hors zone / chunk non chargé). */
    Material type(int x, int y, int z);

    void set(int x, int y, int z, BlockData d);

    /** Hauteur à partir de laquelle on cherche le sol en descendant. */
    int topY(int x, int z);

    int minY();

    int maxY();

    String biome(int x, int y, int z);

    /** Données du bloc (axe d'un tronc, distance d'une feuille...), ou null. */
    BlockData data(int x, int y, int z);

    /** Change le biome (clé minecraft, ex. "warm_ocean") de la cellule 4x4x4 qui contient ce point. */
    void setBiome(int x, int y, int z, String key);

    /** Fait apparaître une créature (clé minecraft, ex. "axolotl"). Sans effet si le canevas ne sait pas le faire. */
    default void spawn(int x, int y, int z, String type) {}
}

final class RegionCanvas implements Canvas {
    private final LimitedRegion r;
    private final int min;
    private final int max;
    private final org.bukkit.World world;

    RegionCanvas(LimitedRegion r, int min, int max) {
        this(r, min, max, null);
    }

    RegionCanvas(LimitedRegion r, int min, int max, org.bukkit.World world) {
        this.r = r;
        this.min = min;
        this.max = max;
        this.world = world;
    }

    @Override
    public void spawn(int x, int y, int z, String type) {
        if (world == null || y < min || y >= max || !r.isInRegion(x, y, z)) return;
        try {
            org.bukkit.entity.EntityType et = org.bukkit.Registry.ENTITY_TYPE.get(org.bukkit.NamespacedKey.minecraft(type));
            if (et == null) return;
            org.bukkit.entity.Entity e = r.spawnEntity(new org.bukkit.Location(world, x + 0.5, y + 0.2, z + 0.5), et);
            if (e != null) e.setPersistent(true);
        } catch (Throwable t) {
            // sans importance : le décor reste
        }
    }

    @Override
    public Material type(int x, int y, int z) {
        if (y < min || y >= max || !r.isInRegion(x, y, z)) return null;
        return r.getType(x, y, z);
    }

    @Override
    public void set(int x, int y, int z, BlockData d) {
        if (y < min || y >= max || !r.isInRegion(x, y, z)) return;
        r.setBlockData(x, y, z, d);
    }

    @Override
    public int topY(int x, int z) {
        return Math.min(max - 1, 280);
    }

    @Override
    public int minY() {
        return min;
    }

    @Override
    public int maxY() {
        return max;
    }

    @Override
    public BlockData data(int x, int y, int z) {
        if (y < min || y >= max || !r.isInRegion(x, y, z)) return null;
        return r.getBlockData(x, y, z);
    }

    @Override
    public String biome(int x, int y, int z) {
        try {
            return r.getBiome(x, y, z).getKey().getKey();
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public void setBiome(int x, int y, int z, String key) {
        if (y < min || y >= max || !r.isInRegion(x, y, z)) return;
        org.bukkit.block.Biome b = BiomeGen.biomeOf(key);
        if (b == null) return;
        try {
            r.setBiome(x, y, z, b);
        } catch (Throwable t) {
            // biome non modifiable : sans importance
        }
    }
}

final class WorldCanvas implements Canvas {
    private final World w;

    WorldCanvas(World w) {
        this.w = w;
    }

    private boolean ok(int x, int y, int z) {
        return y >= w.getMinHeight() && y < w.getMaxHeight() && w.isChunkLoaded(x >> 4, z >> 4);
    }

    @Override
    public Material type(int x, int y, int z) {
        if (!ok(x, y, z)) return null;
        return w.getBlockAt(x, y, z).getType();
    }

    @Override
    public void set(int x, int y, int z, BlockData d) {
        if (!ok(x, y, z)) return;
        w.getBlockAt(x, y, z).setBlockData(d, false);
    }

    @Override
    public int topY(int x, int z) {
        return w.getHighestBlockYAt(x, z);
    }

    @Override
    public int minY() {
        return w.getMinHeight();
    }

    @Override
    public int maxY() {
        return w.getMaxHeight();
    }

    @Override
    public BlockData data(int x, int y, int z) {
        if (!ok(x, y, z)) return null;
        return w.getBlockAt(x, y, z).getBlockData();
    }

    @Override
    public String biome(int x, int y, int z) {
        try {
            return w.getBiome(x, y, z).getKey().getKey();
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public void setBiome(int x, int y, int z, String key) {
        if (!ok(x, y, z)) return;
        org.bukkit.block.Biome b = BiomeGen.biomeOf(key);
        if (b == null) return;
        try {
            w.setBiome(x, y, z, b);
        } catch (Throwable t) {
            // sans importance
        }
    }
}
