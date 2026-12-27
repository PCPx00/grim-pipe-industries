package com.xtri6.grimpipes.item;

import java.util.List;

import com.xtri6.grimpipes.Registration;

import net.minecraft.world.level.Level;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelReader;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * The Reaper Wrench. All of its behavior lives in PipeBlock#useItemOn so that any wrench in the
 * {@code forge:tools/wrench} tag works the same way.
 */
public class WrenchItem extends Item {
    public WrenchItem(Properties properties) {
        super(properties);
    }

    /**
     * Minecraft normally skips a block's right-click handling while you sneak with an item in hand. Pipes need
     * those sneak-clicks (disconnect an end, take a strand out), so let them through, but only on pipes.
     */
    @Override
    public boolean doesSneakBypassUse(ItemStack stack, LevelReader level, BlockPos pos, Player player) {
        return level.getBlockState(pos).is(Registration.PIPE.get());
    }

    @Override
    public void appendHoverText(ItemStack stack, @org.jetbrains.annotations.Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        TooltipText.add(tooltip, Component.translatable("tooltip.grimpipes.wrench.1").withStyle(ChatFormatting.GRAY));
        TooltipText.add(tooltip, Component.translatable("tooltip.grimpipes.wrench.2").withStyle(ChatFormatting.GRAY));
        TooltipText.add(tooltip, Component.translatable("tooltip.grimpipes.wrench.3").withStyle(ChatFormatting.GRAY));
        TooltipText.add(tooltip, Component.translatable("tooltip.grimpipes.wrench.4").withStyle(ChatFormatting.GRAY));
        TooltipText.add(tooltip, Component.translatable("tooltip.grimpipes.wrench.5").withStyle(ChatFormatting.DARK_PURPLE));
        TooltipText.add(tooltip, Component.translatable("tooltip.grimpipes.wrench.6").withStyle(ChatFormatting.DARK_PURPLE));
    }
}
