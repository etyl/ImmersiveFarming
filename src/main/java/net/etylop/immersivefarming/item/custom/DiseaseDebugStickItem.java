package net.etylop.immersivefarming.item.custom;

import net.etylop.immersivefarming.block.custom.Soil;
import net.etylop.immersivefarming.utils.IFFunctions;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Creative tool to test crop diseases: right click a growing crop to make it sick at once (even if it was protected),
 * right click a sick crop to cure it without protecting it. Like the vanilla debug stick, only for operators in creative mode.
 */
public class DiseaseDebugStickItem extends Item {

    public DiseaseDebugStickItem(Properties pProperties) {
        super(pProperties);
    }

    // Runs before the clicked block's own right click action, so plants that harvest on right click (sweet berries) get toggled too
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext pContext) {
        Player player = pContext.getPlayer();
        if (player == null || !player.canUseGameMasterBlocks())
            return InteractionResult.PASS;

        // Clicking a plant acts on the soil below it (any block of a tall plant works)
        Level level = pContext.getLevel();
        BlockPos pos = IFFunctions.getSoilPos(level, pContext.getClickedPos());
        BlockState soil = level.getBlockState(pos);
        if (!(soil.getBlock() instanceof Soil) || !Soil.hasGrowingPlant(level, pos))
            return InteractionResult.PASS;

        // Toggle: cure() and infect() play the effects and only change the soil on the server
        if (Soil.isDiseased(soil))
            Soil.cure(level, pos);
        else
            Soil.infect(level, pos);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    public boolean isFoil(ItemStack pStack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack pStack, @Nullable Level pLevel, List<Component> pTooltipComponents, TooltipFlag pIsAdvanced) {
        pTooltipComponents.add(Component.translatable("item.immersivefarming.disease_debug_stick.tooltip").withStyle(ChatFormatting.GRAY));
    }
}
