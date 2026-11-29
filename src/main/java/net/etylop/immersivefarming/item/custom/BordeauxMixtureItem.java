package net.etylop.immersivefarming.item.custom;

import net.etylop.immersivefarming.block.custom.Soil;
import net.etylop.immersivefarming.utils.IFFunctions;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Hand-applied fungicide: right click a growing crop to cure it and protect it from diseases until it is fully grown.
 * Uses are the item's durability (vanilla bar), an empty bottle leaves a glass bottle.
 */
public class BordeauxMixtureItem extends Item {

    public static final int USES = 32;
    /** Tint of the liquid in the bottle (layer 0 of the item model) */
    public static final int COLOR = 0x2EC4B6;
    /** Before 0.6, remaining uses were stored in this tag, out of 8 */
    private static final String LEGACY_NBT_USES = "uses";
    private static final int LEGACY_USES = 8;

    public BordeauxMixtureItem(Properties pProperties) {
        super(pProperties);
    }

    @Override
    public void verifyTagAfterLoad(CompoundTag pTag) {
        super.verifyTagAfterLoad(pTag);
        // Old bottles keep their share of uses (3/8 left -> 12/32 left). Bottles without tag were full and stay full
        if (pTag.contains(LEGACY_NBT_USES, Tag.TAG_ANY_NUMERIC)) {
            int uses = Mth.clamp(pTag.getInt(LEGACY_NBT_USES), 1, LEGACY_USES);
            pTag.remove(LEGACY_NBT_USES);
            pTag.putInt(ItemStack.TAG_DAMAGE, USES - uses * USES / LEGACY_USES);
        }
    }

    @Override
    public InteractionResult useOn(UseOnContext pContext) {
        // Clicking a plant treats the soil below it (any block of a tall plant works)
        Level level = pContext.getLevel();
        BlockPos pos = IFFunctions.getSoilPos(level, pContext.getClickedPos());
        BlockState soil = level.getBlockState(pos);
        if (!(soil.getBlock() instanceof Soil) || !Soil.hasGrowingPlant(level, pos))
            return InteractionResult.PASS;
        // Nothing to do: already protected and healthy
        if (soil.getValue(Soil.PROTECTED) && !soil.getValue(Soil.CONTAMINATED))
            return InteractionResult.PASS;

        Player player = pContext.getPlayer();
        level.playSound(player, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.PLAYERS, 0.8F, 1.0F);
        if (!level.isClientSide()) {
            // treat() plays the cure effects
            Soil.treat(level, pos);

            if (player == null || !player.getAbilities().instabuild) {
                // Not hurtAndBreak: it would apply Unbreaking, play the break sound and lose the glass bottle
                ItemStack stack = pContext.getItemInHand();
                int damage = stack.getDamageValue() + 1;
                if (damage < stack.getMaxDamage()) {
                    stack.setDamageValue(damage);
                } else if (player != null) {
                    player.setItemInHand(pContext.getHand(), new ItemStack(Items.GLASS_BOTTLE));
                } else {
                    stack.shrink(1);
                }
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    // Durability items accept Unbreaking and Mending otherwise
    @Override
    public boolean isEnchantable(ItemStack pStack) {
        return false;
    }

    @Override
    public boolean isBookEnchantable(ItemStack stack, ItemStack book) {
        return false;
    }
}
