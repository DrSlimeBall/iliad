package com.slime.iliadmod.worldgen;

import com.slime.iliadmod.worldgen.map.BiomeMap;
import com.slime.iliadmod.worldgen.map.BiomeMapManager;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

public class MapBiomeSource extends BiomeSource {

    public static final MapCodec<MapBiomeSource> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
            ResourceLocation.CODEC.fieldOf("map").forGetter(s -> s.mapId),
            Codec.INT.optionalFieldOf("scale", 256).forGetter(s -> s.scale),

            // 世界(0,0)对应到图片哪个像素
            Codec.INT.optionalFieldOf("anchor_px", 0).forGetter(s -> s.anchorPx),
            Codec.INT.optionalFieldOf("anchor_pz", 0).forGetter(s -> s.anchorPz),

            // ---- 边界柔化参数（可选，不写=关闭）----
            // 域扭曲：让边界变弯曲
            Codec.DOUBLE.optionalFieldOf("warp_scale", 0.0).forGetter(s -> s.warpScale),
            Codec.DOUBLE.optionalFieldOf("warp_strength", 0.0).forGetter(s -> s.warpStrength),

            // 混合带：让边界交错
            Codec.INT.optionalFieldOf("blend_radius", 0).forGetter(s -> s.blendRadius),
            Codec.DOUBLE.optionalFieldOf("blend_noise_scale", 0.0).forGetter(s -> s.blendNoiseScale),

            Biome.CODEC.listOf().fieldOf("biomes").forGetter(s -> s.possibleBiomes),
            Biome.CODEC.fieldOf("fallback").forGetter(s -> s.fallback)
    ).apply(inst, MapBiomeSource::new));

    private final ResourceLocation mapId;
    private final int scale;
    private final int anchorPx;
    private final int anchorPz;

    private final double warpScale;
    private final double warpStrength;

    private final int blendRadius;
    private final double blendNoiseScale;

    private final List<Holder<Biome>> possibleBiomes;
    private final Holder<Biome> fallback;

    // biomeId -> holder（从 possibleBiomes 构建）
    private final Map<ResourceLocation, Holder<Biome>> biomeById;

    // 噪声（由 withSeed 注入，确保跟世界种子绑定）
    private final long seed;
    private final NormalNoise warpNoiseX;
    private final NormalNoise warpNoiseZ;
    private final NormalNoise blendNoise;

    /**
     * Codec 会调用这个构造；噪声在 withSeed 后才真正创建
     */
    public MapBiomeSource(ResourceLocation mapId,
                          int scale, int anchorPx, int anchorPz,
                          double warpScale, double warpStrength,
                          int blendRadius, double blendNoiseScale,
                          List<Holder<Biome>> biomes, Holder<Biome> fallback) {
        this(mapId, scale, anchorPx, anchorPz,
                warpScale, warpStrength,
                blendRadius, blendNoiseScale,
                biomes, fallback,
                0L, null, null, null);
    }

    private MapBiomeSource(ResourceLocation mapId,
                           int scale, int anchorPx, int anchorPz,
                           double warpScale, double warpStrength,
                           int blendRadius, double blendNoiseScale,
                           List<Holder<Biome>> biomes, Holder<Biome> fallback,
                           long seed,
                           NormalNoise warpNoiseX, NormalNoise warpNoiseZ, NormalNoise blendNoise) {
        super();
        this.mapId = mapId;
        this.scale = Math.max(1, scale);
        this.anchorPx = anchorPx;
        this.anchorPz = anchorPz;

        this.warpScale = warpScale;
        this.warpStrength = warpStrength;

        this.blendRadius = Math.max(0, blendRadius);
        this.blendNoiseScale = blendNoiseScale;

        this.possibleBiomes = merge(biomes, fallback);
        this.fallback = fallback;

        this.biomeById = new Object2ObjectOpenHashMap<>();
        for (Holder<Biome> h : this.possibleBiomes) {
            h.unwrapKey().ifPresent(k -> biomeById.put(k.location(), h));
        }

        this.seed = seed;
        this.warpNoiseX = warpNoiseX;
        this.warpNoiseZ = warpNoiseZ;
        this.blendNoise = blendNoise;
    }

    private static List<Holder<Biome>> merge(List<Holder<Biome>> biomes, Holder<Biome> fallback) {
        LinkedHashSet<Holder<Biome>> set = new LinkedHashSet<>(biomes);
        set.add(fallback);
        return List.copyOf(set);
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return possibleBiomes.stream();
    }

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ, Climate.Sampler sampler) {
        int x = quartX << 2;
        int z = quartZ << 2;

        BiomeMap map = BiomeMapManager.get(mapId);
        if (map == null) return fallback;

        // 1) 域扭曲（让边界弯曲）
        int wx = x;
        int wz = z;
        if (isWarpEnabled()) {
            double nx = warpNoiseX.getValue(x / warpScale, 0.0, z / warpScale);
            double nz = warpNoiseZ.getValue((x + 1987) / warpScale, 0.0, (z - 2543) / warpScale);
            wx = Mth.floor(x + nx * warpStrength);
            wz = Mth.floor(z + nz * warpStrength);
        }

        // 2) world -> pixel（带 localX/localZ 用于混合带判断）
        int cellX = Math.floorDiv(wx, scale);
        int cellZ = Math.floorDiv(wz, scale);
        int localX = wx - cellX * scale; // [0, scale)
        int localZ = wz - cellZ * scale; // [0, scale)

        int px = cellX + anchorPx;
        int pz = cellZ + anchorPz;

        Holder<Biome> base = holderFromMap(map, px, pz);
        if (base == null) base = fallback;

        // 3) 混合带（让边界交错）
        if (isBlendEnabled()) {
            Holder<Biome> blended = tryBlend(map, base, wx, wz, px, pz, localX, localZ);
            if (blended != null) return blended;
        }

        return base;
    }

    private Holder<Biome> holderFromMap(BiomeMap map, int px, int pz) {
        ResourceLocation biomeId = map.sample(px, pz);
        if (biomeId == null) return null;
        return biomeById.getOrDefault(biomeId, fallback);
    }

    private Holder<Biome> tryBlend(BiomeMap map,
                                   Holder<Biome> base,
                                   int wx, int wz,
                                   int px, int pz,
                                   int localX, int localZ) {

        int distLeft = localX;
        int distRight = (scale - 1) - localX;
        int distTop = localZ;
        int distBottom = (scale - 1) - localZ;

        int min = distLeft;
        int dir = 0; // 0=L,1=R,2=T,3=B
        if (distRight < min) { min = distRight; dir = 1; }
        if (distTop < min) { min = distTop; dir = 2; }
        if (distBottom < min) { min = distBottom; dir = 3; }

        if (min >= blendRadius) return null;

        int npx = px;
        int npz = pz;
        switch (dir) {
            case 0 -> npx = px - 1;
            case 1 -> npx = px + 1;
            case 2 -> npz = pz - 1;
            case 3 -> npz = pz + 1;
        }

        Holder<Biome> neighbor = holderFromMap(map, npx, npz);
        if (neighbor == null) neighbor = fallback;

        if (neighbor.equals(base)) return null;

        double pNeighbor = (blendRadius - min) / (double) blendRadius; // 越靠边越大
        double r = noise01(wx, wz, dir);

        return (r < pNeighbor) ? neighbor : base;
    }

    private double noise01(int x, int z, int salt) {
        double v = blendNoise.getValue(
                (x + salt * 1013) / blendNoiseScale,
                0.0,
                (z - salt * 1663) / blendNoiseScale
        );
        return (v + 1.0) * 0.5;
    }

    private boolean isWarpEnabled() {
        return warpStrength > 0.0 && warpScale > 0.0 && warpNoiseX != null && warpNoiseZ != null;
    }

    private boolean isBlendEnabled() {
        return blendRadius > 0 && blendNoiseScale > 0.0 && blendNoise != null;
    }

    private static NormalNoise makeNoise(long seed, int salt) {
        RandomSource rs = RandomSource.create(seed ^ (salt * 0x9E3779B97F4A7C15L));
        return NormalNoise.create(rs, -2, 1.0, 1.0, 1.0);
    }

    /**
     * 不加 @Override：避免你那边映射/签名差异导致“未从其超类重写”编译失败。
     * 如果父类确实有 withSeed(long)，这里依然会覆盖并被调用。
     */
    public BiomeSource withSeed(long seed) {
        if (this.seed == seed) return this;

        NormalNoise wx = null, wz = null, bn = null;

        if (warpStrength > 0.0 && warpScale > 0.0) {
            wx = makeNoise(seed, 11);
            wz = makeNoise(seed, 19);
        }
        if (blendRadius > 0 && blendNoiseScale > 0.0) {
            bn = makeNoise(seed, 29);
        }

        return new MapBiomeSource(
                mapId,
                scale, anchorPx, anchorPz,
                warpScale, warpStrength,
                blendRadius, blendNoiseScale,
                possibleBiomes, fallback,
                seed, wx, wz, bn
        );
    }

    @Override
    public MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }
}