package com.slime.iliadmod.worldgen;

import com.slime.iliadmod.Iliadmod;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.BiomeSource;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public final class ModBiomeSources {
    public static final DeferredRegister<MapCodec<? extends BiomeSource>> REGISTER =
            DeferredRegister.create(Registries.BIOME_SOURCE, Iliadmod.MODID);

    public static final Supplier<MapCodec<MapBiomeSource>> MAP =
            REGISTER.register("map_biome_source", () -> MapBiomeSource.CODEC);

    private ModBiomeSources() {}
}