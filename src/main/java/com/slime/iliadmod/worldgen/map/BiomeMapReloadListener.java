package com.slime.iliadmod.worldgen.map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

public class BiomeMapReloadListener extends SimplePreparableReloadListener<Map<ResourceLocation, BiomeMap>> {

    @Override
    protected Map<ResourceLocation, BiomeMap> prepare(ResourceManager rm, ProfilerFiller profiler) {
        Map<ResourceLocation, BiomeMap> result = new HashMap<>();

        // 找到所有 *_palette.json
        Map<ResourceLocation, Resource> palettes =
                rm.listResources("biome_maps", loc -> loc.getPath().endsWith("_palette.json"));

        for (ResourceLocation paletteLoc : palettes.keySet()) {
            // 由 biome_maps/middle_earth_palette.json 推出 mapId = <ns>:middle_earth
            String path = paletteLoc.getPath(); // biome_maps/xxx_palette.json
            String baseName = path.substring("biome_maps/".length(), path.length() - "_palette.json".length());
            ResourceLocation mapId = ResourceLocation.fromNamespaceAndPath(paletteLoc.getNamespace(), baseName);

            ResourceLocation pngLoc = ResourceLocation.fromNamespaceAndPath(
                    paletteLoc.getNamespace(),
                    "biome_maps/" + baseName + ".png"
            );

            try {
                Map<Integer, ResourceLocation> palette = loadPalette(rm, paletteLoc);
                BiomeMap map = loadPngAsBiomeMap(rm, pngLoc, palette);
                result.put(mapId, map);
            } catch (Exception ex) {
                // 这里抛异常会让数据包加载失败（更容易发现问题）
                throw new IllegalStateException("Failed to load biome map: " + mapId + " from " + pngLoc + " / " + paletteLoc, ex);
            }
        }

        return result;
    }

    @Override
    protected void apply(Map<ResourceLocation, BiomeMap> prepared, ResourceManager rm, ProfilerFiller profiler) {
        BiomeMapManager.replaceAll(prepared);
    }

    private static Map<Integer, ResourceLocation> loadPalette(ResourceManager rm, ResourceLocation paletteLoc) throws Exception {
        Resource res = rm.getResourceOrThrow(paletteLoc);
        JsonObject obj = GsonHelper.parse(res.openAsReader());

        Map<Integer, ResourceLocation> palette = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            String hex = e.getKey().trim();
            String biomeId = e.getValue().getAsString();

            int rgb = Integer.parseInt(hex, 16) & 0xFFFFFF; // 0xRRGGBB
            palette.put(rgb, ResourceLocation.parse(biomeId));
        }
        return palette;
    }

    private static BiomeMap loadPngAsBiomeMap(ResourceManager rm, ResourceLocation pngLoc, Map<Integer, ResourceLocation> palette) throws Exception {
        Resource res = rm.getResourceOrThrow(pngLoc);

        try (InputStream in = res.open()) {
            NativeImage img = NativeImage.read(in);
            int w = img.getWidth();
            int h = img.getHeight();

            ResourceLocation[] pixels = new ResourceLocation[w * h];

            for (int z = 0; z < h; z++) {
                for (int x = 0; x < w; x++) {
                    int abgr = img.getPixelRGBA(x, z);
                    // NativeImage.getPixel 是 ABGR，需要转成 RGB
                    int r = (abgr) & 0xFF;
                    int g = (abgr >> 8) & 0xFF;
                    int b = (abgr >> 16) & 0xFF;
                    int rgb = (r << 16) | (g << 8) | b;

                    pixels[z * w + x] = palette.get(rgb); // 可能为 null（表示没在 palette 里）
                }
            }

            img.close();
            return new BiomeMap(w, h, pixels);
        }
    }
}
