package com.slime.iliadmod.worldgen.map;

import net.minecraft.resources.ResourceLocation;

public final class BiomeMap {
    private final int width;
    private final int height;
    private final ResourceLocation[] pixels; // length = width*height, may contain null

    public BiomeMap(int width, int height, ResourceLocation[] pixels) {
        this.width = width;
        this.height = height;
        this.pixels = pixels;
    }

    public ResourceLocation sample(int px, int pz) {
        if (px < 0 || pz < 0 || px >= width || pz >= height) return null;
        return pixels[pz * width + px];
    }

    public int width() { return width; }
    public int height() { return height; }
}