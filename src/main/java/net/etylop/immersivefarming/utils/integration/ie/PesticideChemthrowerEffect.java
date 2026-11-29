package net.etylop.immersivefarming.utils.integration.ie;

import blusunrize.immersiveengineering.api.tool.ChemthrowerHandler;
import net.etylop.immersivefarming.block.custom.Soil;
import net.etylop.immersivefarming.utils.IFFunctions;
import net.etylop.immersivefarming.utils.ModTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Pesticide sprayed with IE's chemical thrower (or chemthrower turret) cures and protects the crops it hits,
 * like Bordeaux mixture.
 */
public class PesticideChemthrowerEffect extends ChemthrowerHandler.ChemthrowerEffect {
    // IE fills its effect list in its parallel common setup: call this from enqueueWork, on the main thread.
    // Pesticide must never be in #minecraft:water, IE uses the first matching tag and registers its water effect first.
    public static void register() {
        ChemthrowerHandler.registerEffect(ModTags.Fluids.PESTICIDE, new PesticideChemthrowerEffect());
    }

    @Override
    public void applyToEntity(LivingEntity target, @Nullable Player shooter, ItemStack thrower, Fluid fluid) {
    }

    // Called on the server only, the shooter is null for turrets. Shots go through crops without a collision box
    // and land on the soil, other plants are walked down to their soil.
    @Override
    public void applyToBlock(Level level, HitResult mop, @Nullable Player shooter, ItemStack thrower, Fluid fluid) {
        if (level.isClientSide || !(mop instanceof BlockHitResult hit) || hit.getType() == HitResult.Type.MISS) return;
        // Does nothing on crops already protected, so the stream of shots doesn't repeat the effects
        Soil.treat(level, IFFunctions.getSoilPos(level, hit.getBlockPos()));
    }
}
