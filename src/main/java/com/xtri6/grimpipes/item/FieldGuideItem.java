package com.xtri6.grimpipes.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** Reaper Field Guide: right-click to read how everything works. */
public class FieldGuideItem extends Item {
    public FieldGuideItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide) {
            com.xtri6.grimpipes.client.ClientHooks.openGuide();
        } else {
            com.xtri6.grimpipes.network.Deeds.done(player, com.xtri6.grimpipes.network.Deeds.READ_GUIDE, 1);
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @org.jetbrains.annotations.Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        TooltipText.add(tooltip, Component.translatable("tooltip.grimpipes.field_guide").withStyle(ChatFormatting.GRAY));
    }
}
