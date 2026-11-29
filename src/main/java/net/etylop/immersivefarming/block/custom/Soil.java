package net.etylop.immersivefarming.block.custom;

import net.etylop.immersivefarming.block.IFBlocks;
import net.etylop.immersivefarming.block.entity.SprinklerRegistry;
import net.etylop.immersivefarming.config.IFConfig;
import net.etylop.immersivefarming.particle.IFParticles;
import net.etylop.immersivefarming.utils.IFFunctions;
import net.etylop.immersivefarming.utils.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraftforge.common.IPlantable;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.ToolActions;
import org.jetbrains.annotations.Nullable;

import java.util.List;

import static net.etylop.immersivefarming.utils.IFFunctions.getHoeSpeed;

public class Soil extends FarmBlock {
    public static final int TILL_MAX = 7;
    public static final IntegerProperty TILL = IntegerProperty.create("till",0,TILL_MAX);
    public static final int FERTILITY_MAX = 2;
    public static final IntegerProperty FERTILITY = IntegerProperty.create("fertility", 0, FERTILITY_MAX);

    public static final IntegerProperty WATER = MOISTURE;
    // Next to a water block
    public static final int WATER_FLOODED = MAX_MOISTURE;
    // Max level reached by watering
    public static final int WATER_SATURATED = WATER_FLOODED - 1;

    private static final IFConfig.CropConfig cropConfig = IFConfig.get().cropConfig;

    // Sick crop: it stops growing until it is cured, and contaminates the crops around it
    public static final BooleanProperty CONTAMINATED = BooleanProperty.create("contaminated");
    // Treated (Bordeaux mixture, pesticide sprinkler or chemical thrower): the crop can't get sick until it is fully grown (or removed)
    public static final BooleanProperty PROTECTED = BooleanProperty.create("protected");

    // Progress towards rich soil (one step per crop grown to maturity on it), RICHNESS_MAX = rich.
    // Rich soil gives a yield bonus, see RichSoilYieldModifier.
    public static final int RICHNESS_MAX = 10;
    public static final IntegerProperty RICHNESS = IntegerProperty.create("richness", 0, RICHNESS_MAX);


    public Soil(Properties properties) {
        super(properties);
        this.registerDefaultState(
            this.stateDefinition.any()
                .setValue(TILL, 0)
                .setValue(FERTILITY, 0)
                .setValue(CONTAMINATED, false)
                .setValue(PROTECTED, false)
                .setValue(RICHNESS, 0)
        );
    }

    public static BlockState fromFarmland(BlockState farmland) {
        return IFBlocks.SOIL.get().defaultBlockState()
                .setValue(TILL, TILL_MAX)
                .setValue(WATER, Math.min(farmland.getOptionalValue(MOISTURE).orElse(0), WATER_SATURATED))
                .setValue(RICHNESS, farmland.is(ModTags.Blocks.RICH_FARMLAND) ? RICHNESS_MAX : 0);
    }

    public static boolean isRich(BlockState state) {
        return state.getBlock() instanceof Soil && state.getValue(RICHNESS) == RICHNESS_MAX;
    }

    /** Soil after a crop matured on it: one step closer to rich soil. */
    public static BlockState enrich(BlockState state) {
        int richness = state.getValue(RICHNESS);
        int needed = cropConfig.harvests_to_enrich.get();
        if (needed == 0 || richness == RICHNESS_MAX) return state;
        return state.setValue(RICHNESS, richness + 1 >= needed ? RICHNESS_MAX : richness + 1);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> pBuilder) {
        super.createBlockStateDefinition(pBuilder);
        pBuilder.add(TILL);
        pBuilder.add(FERTILITY);
        pBuilder.add(CONTAMINATED);
        pBuilder.add(PROTECTED);
        pBuilder.add(RICHNESS);
    }


    @Override
    public boolean canSustainPlant(BlockState state, BlockGetter level, BlockPos pos, Direction facing, IPlantable plantable) {
        if (state.hasProperty(Soil.TILL) && state.getValue(Soil.TILL) == Soil.TILL_MAX) {
            BlockState farmlandState = Blocks.FARMLAND.defaultBlockState();
            return farmlandState.canSustainPlant(level, pos, facing, plantable);
        }
        return false;
    }

    // Soil can't be trampled: only apply the regular fall damage (skips FarmBlock#fallOn)
    @Override
    public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float fallDistance) {
        entity.causeFallDamage(fallDistance, 1.0F, entity.damageSources().fall());
    }

    @Nullable
    @Override
    public BlockState getToolModifiedState(BlockState state, UseOnContext context, ToolAction toolAction, boolean simulate) {
        if (toolAction == ToolActions.SHOVEL_FLATTEN) {
            Block richSoil = isRich(state) ? IFFunctions.getRichSoilBlock() : null;
            return richSoil != null ? richSoil.defaultBlockState() : Blocks.DIRT.defaultBlockState();
        }
        // Called by hoes, and by any modded tool or machine able to till (Create plough, Tinkers', Mekanism...)
        if (toolAction == ToolActions.HOE_TILL) {
            int till = state.getValue(TILL);
            if (till >= TILL_MAX || context.getClickedFace() == Direction.DOWN ||
                !context.getLevel().getBlockState(context.getClickedPos().above()).isAir()) {
                return null;
            }
            return state.setValue(TILL, Math.min(TILL_MAX, till + getHoeSpeed(context.getItemInHand())));
        }
        return super.getToolModifiedState(state, context, toolAction, simulate);
    }

    // Rich soil drops Farmer's Delight rich soil instead of dirt, when that mod is installed
    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        Block richSoil = isRich(state) ? IFFunctions.getRichSoilBlock() : null;
        if (richSoil == null) return drops;
        return drops.stream()
                .map(stack -> stack.is(Items.DIRT) ? new ItemStack(richSoil, stack.getCount()) : stack)
                .toList();
    }

    @Override
    public void randomTick(BlockState pState, ServerLevel pLevel, BlockPos pPos, RandomSource pRandom) {
        BlockState newState = pState;

        // Update water level
        int water = pState.getValue(WATER);
        int sprinkler = SprinklerRegistry.getWatering(pLevel, pPos);
        if (isNextToWater(pLevel, pPos)) {
            water = WATER_FLOODED;
        }
        else if (water == WATER_FLOODED) {
            water = WATER_SATURATED;
        }
        else if (sprinkler != SprinklerRegistry.NONE || pLevel.isRainingAt(pPos.above())) {
            water = Math.min(WATER_SATURATED, water + 1);
        }
        else if (water > 0 && pRandom.nextDouble() < cropConfig.evaporation.get()) {
            water--;
        }
        newState = newState.setValue(WATER, water);

        // Update the crop's health. A sick crop doesn't die, it stops growing (see IFEvents#onCropGrowth) until cured.
        // C=1 P=1 can only come from commands: it counts as protected and is normalised here.
        boolean wasSick = isDiseased(pState);
        boolean growingPlant = hasGrowingPlant(pLevel, pPos);
        if (!growingPlant) {
            // Fallback for crops removed without a shape update: the state only lasts for the crop it was applied to
            newState = newState.setValue(CONTAMINATED, false).setValue(PROTECTED, false);
        }
        else if (sprinkler == SprinklerRegistry.TREATED_WATER) {
            // Pesticide sprinklers cure and protect the crops in their range
            newState = newState.setValue(CONTAMINATED, false).setValue(PROTECTED, true);
        }
        else if (pState.getValue(PROTECTED)) {
            newState = newState.setValue(CONTAMINATED, false);
        }
        else if (!pState.getValue(CONTAMINATED) && pRandom.nextDouble() < cropConfig.start_contamination.get()) {
            newState = newState.setValue(CONTAMINATED, true);
            outbreakEffects(pLevel, pPos, pRandom);
        }

        if (newState != pState) {
            pLevel.setBlock(pPos, newState, Block.UPDATE_CLIENTS);
        }
        if (wasSick && growingPlant && sprinkler == SprinklerRegistry.TREATED_WATER) {
            cureEffects(pLevel, pPos, true);
        }
        if (wasSick && isDiseased(newState)) {
            spreadDisease(pLevel, pPos, pRandom);
        }
    }

    /**
     * Each growing crop around a sick one (diagonals and one block up or down included) may catch the disease.
     * It mostly spreads within a species: a crop of another species only catches it with a cross_species_spread share of the chance.
     */
    private static void spreadDisease(ServerLevel level, BlockPos pos, RandomSource random) {
        double chance = cropConfig.contamination_spread.get();
        if (chance <= 0) return;
        double crossSpecies = cropConfig.cross_species_spread.get();
        // Plant of the sick crop, only read once a neighbour passed the first roll
        BlockState sickPlant = null;
        Item species = null;
        for (BlockPos n : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            // Roll first, it is the cheapest check
            if (n.equals(pos) || random.nextDouble() >= chance || !level.isLoaded(n)) continue;
            BlockState neighbour = level.getBlockState(n);
            if (!(neighbour.getBlock() instanceof Soil) || neighbour.getValue(CONTAMINATED) || neighbour.getValue(PROTECTED)) continue;
            if (crossSpecies < 1) {
                // Species = seed or plant item (what pick-block gives) of the plant right above the soil: the lower half or base
                // block of tall plants, so it compares the same way from any soil, and it stays the same when a crop swaps blocks
                // while growing (Farmer's Delight tomatoes). Falls back to the block when the plant has no item.
                if (sickPlant == null) {
                    sickPlant = level.getBlockState(pos.above());
                    species = speciesOf(level, pos.above(), sickPlant);
                }
                BlockPos plantPos = n.above();
                BlockState plant = level.getBlockState(plantPos);
                Item plantSpecies = speciesOf(level, plantPos, plant);
                boolean sameSpecies = species != null && plantSpecies != null ? species == plantSpecies : plant.is(sickPlant.getBlock());
                if (!sameSpecies && random.nextDouble() >= crossSpecies) continue;
            }
            if (!hasGrowingPlant(level, n)) continue;
            // Crops in range of a pesticide sprinkler can't catch it (SprinklerRegistry is server only, as is this)
            if (SprinklerRegistry.getWatering(level, n) == SprinklerRegistry.TREATED_WATER) continue;
            BlockPos target = n.immutable();
            level.setBlock(target, neighbour.setValue(CONTAMINATED, true), Block.UPDATE_CLIENTS);
            diseaseEffects(level, target, random, 4);
        }
    }

    // Seed or plant item of a plant, null when it has none
    @Nullable
    @SuppressWarnings("deprecation")
    private static Item speciesOf(BlockGetter level, BlockPos plantPos, BlockState plant) {
        ItemStack seed = plant.getBlock().getCloneItemStack(level, plantPos, plant);
        return seed.isEmpty() ? null : seed.getItem();
    }

    private static void outbreakEffects(ServerLevel level, BlockPos pos, RandomSource random) {
        diseaseEffects(level, pos, random, 8);
    }

    // A puff of spores and a soft sound at the plant that just got sick
    private static void diseaseEffects(ServerLevel level, BlockPos pos, RandomSource random, int spores) {
        level.sendParticles(IFParticles.CONTAMINATION_PARTICLES.get(), pos.getX() + .5, pos.getY() + 1.2, pos.getZ() + .5, spores, .25, .15, .25, 0);
        level.playSound(null, pos, SoundEvents.FUNGUS_PLACE, SoundSource.BLOCKS, 0.4F, 0.6F + 0.3F * random.nextFloat());
    }

    /** Whether the soil holds a sick crop, which doesn't grow and contaminates its neighbours (protection wins over the disease). */
    public static boolean isDiseased(BlockState state) {
        return state.getBlock() instanceof Soil && state.getValue(CONTAMINATED) && !state.getValue(PROTECTED);
    }

    /**
     * Cures the crop on this soil and protects it until it is fully grown (Bordeaux mixture, pesticide spray).
     * Returns whether there was something to do: a growing crop not already protected. Only changes the soil on the server,
     * and does nothing when called again on the same crop.
     */
    public static boolean treat(Level level, BlockPos soilPos) {
        BlockState state = level.getBlockState(soilPos);
        if (!(state.getBlock() instanceof Soil) || (state.getValue(PROTECTED) && !state.getValue(CONTAMINATED))) return false;
        if (!hasGrowingPlant(level, soilPos)) return false;
        if (level instanceof ServerLevel serverLevel) {
            boolean wasSick = isDiseased(state);
            level.setBlock(soilPos, state.setValue(CONTAMINATED, false).setValue(PROTECTED, true), Block.UPDATE_CLIENTS);
            cureEffects(serverLevel, soilPos, wasSick);
        }
        return true;
    }

    /**
     * Makes the crop on this soil sick at once, even if it was protected, with the effects of a natural outbreak (disease debug stick).
     * Returns whether there was a growing crop to infect. Only changes the soil on the server.
     */
    public static boolean infect(Level level, BlockPos soilPos) {
        BlockState state = level.getBlockState(soilPos);
        if (!(state.getBlock() instanceof Soil) || !hasGrowingPlant(level, soilPos)) return false;
        if (level instanceof ServerLevel serverLevel) {
            level.setBlock(soilPos, state.setValue(CONTAMINATED, true).setValue(PROTECTED, false), Block.UPDATE_CLIENTS);
            outbreakEffects(serverLevel, soilPos, serverLevel.getRandom());
        }
        return true;
    }

    /**
     * Cures the sick crop on this soil without protecting it: it is healthy again and can get sick again (disease debug stick).
     * Returns whether the crop was sick. Only changes the soil on the server.
     */
    public static boolean cure(Level level, BlockPos soilPos) {
        BlockState state = level.getBlockState(soilPos);
        if (!isDiseased(state)) return false;
        if (level instanceof ServerLevel serverLevel) {
            level.setBlock(soilPos, state.setValue(CONTAMINATED, false), Block.UPDATE_CLIENTS);
            cureEffects(serverLevel, soilPos, true);
        }
        return true;
    }

    // A glint of copper, and the spores scattering if the crop was sick
    static void cureEffects(ServerLevel level, BlockPos pos, boolean wasSick) {
        double x = pos.getX() + .5, y = pos.getY() + 1.3, z = pos.getZ() + .5;
        level.sendParticles(ParticleTypes.SCRAPE, x, y, z, 8, .3, .25, .3, 0);
        if (wasSick) {
            level.sendParticles(IFParticles.CONTAMINATION_PARTICLES.get(), x, y, z, 6, .35, .2, .35, 0.02);
            level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.25F, 1.6F);
        }
    }

    // Harvesting or breaking the crop (or letting it mature) clears its disease and protection at once,
    // so a seed planted afterwards starts healthy. Crop growth uses flag 2, which still sends shape updates.
    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        BlockState result = super.updateShape(state, direction, neighborState, level, pos, neighborPos);
        if (direction == Direction.UP && result.is(this) && (result.getValue(CONTAMINATED) || result.getValue(PROTECTED))
                && !hasGrowingPlant(level, pos)) {
            result = result.setValue(CONTAMINATED, false).setValue(PROTECTED, false);
        }
        return result;
    }

    // Rising spores and flies circling the sick plant
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!isDiseased(state)) return;
        int height = Mth.clamp(IFFunctions.getPlantTop(level, pos.above()).getY() - pos.getY(), 1, 3);
        // Few spores: the withered plant already marks the disease, more spores turn a sick field into a haze
        if (random.nextFloat() < 0.6F) {
            level.addParticle(IFParticles.CONTAMINATION_PARTICLES.get(),
                    pos.getX() + .2 + .6 * random.nextDouble(), pos.getY() + 1.0 + .4 * height * random.nextDouble(), pos.getZ() + .2 + .6 * random.nextDouble(),
                    0, 0.01, 0);
        }
        if (random.nextFloat() < 0.2F) {
            // The fly circles around its spawn position
            level.addParticle(IFParticles.DISEASE_FLY.get(),
                    pos.getX() + .5, pos.getY() + 1.15 + .3 * height * random.nextDouble(), pos.getZ() + .5, 0, 0, 0);
        }
    }

    private static boolean isNextToWater(LevelReader pLevel, BlockPos pPos) {
        for (BlockPos blockpos : BlockPos.betweenClosed(pPos.offset(-1, 0, -1), pPos.offset(1, 1, 1))) {
            if (pLevel.getFluidState(blockpos).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the soil holds a crop that can be contaminated: one that is still growing (not fully grown). */
    public static boolean hasGrowingPlant(BlockGetter pLevel, BlockPos pPos) {
        BlockState plant = pLevel.getBlockState(pPos.above());
        if (!IFFunctions.isGrowing(plant)) return false;
        BlockState state = pLevel.getBlockState(pPos);
        return plant.getBlock() instanceof net.minecraftforge.common.IPlantable && state.canSustainPlant(pLevel, pPos, Direction.UP, (net.minecraftforge.common.IPlantable)plant.getBlock());
    }

    @Override
    public boolean isFertile(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(WATER)>0;
    }
}
