package com.slime.iliadmod.worldgen.map;

import net.minecraft.resources.ResourceLocation;

import java.util.Map;

public final class BiomeMapManager {
    private BiomeMapManager() {}

    // 用 volatile：reload 时整体替换，生成线程读取安全
    private static volatile Map<ResourceLocation, BiomeMap> MAPS = Map.of();

    public static BiomeMap get(ResourceLocation id) {
        return MAPS.get(id);
    }

    public static void replaceAll(Map<ResourceLocation, BiomeMap> newMaps) {
        MAPS = Map.copyOf(newMaps);
    }
}
