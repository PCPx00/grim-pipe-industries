package com.xtri6.grimpipes.block;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.network.Endpoint;
import com.xtri6.grimpipes.network.LineReport;
import com.xtri6.grimpipes.network.LineReport.Status;
import com.xtri6.grimpipes.network.NetworkManager;
import com.xtri6.grimpipes.network.PipeNetwork;
import com.xtri6.grimpipes.packet.Packets;
import com.xtri6.grimpipes.pipe.PipeType;
import com.xtri6.grimpipes.pipe.ResourceKind;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;

/** Checks the line next to it every two seconds and raises or clears its alarm. */
public class WatcherBlockEntity extends BlockEntity {
    private static final int CHECK_TICKS = 40;
    /** Checks in a row that must agree, so a short hiccup doesn't set it off (or clear it). */
    private static final int AGREE = 2;

    private WatcherSettings settings = WatcherSettings.DEFAULT;
    @Nullable
    private UUID owner;
    private int disagree;
    /** What the last look found, before the alarm itself has made up its mind. */
    private boolean wrong;
    private Component status = Component.translatable("gui.grimpipes.watcher.status.starting");

    public WatcherBlockEntity(BlockPos pos, BlockState state) {
        super(Registration.WATCHER_ENTITY.get(), pos, state);
    }

    public WatcherSettings settings() {
        return settings;
    }

    public void setOwner(UUID owner) {
        this.owner = owner;
        setChanged();
    }

    public boolean alert() {
        return getBlockState().getValue(WatcherBlock.LIT);
    }

    /** Settings from the screen; anything out of range is pulled back in. */
    public void apply(WatcherSettings s) {
        settings = new WatcherSettings(s.name().strip(), s.strand() >= 0 && s.strand() < PipeType.COUNT ? s.strand() : -1, s.low(),
                Math.max(1, Math.min(WatcherSettings.MAX_AMOUNT, s.amount())), s.item().copyWithCount(1), s.message());
        disagree = AGREE; // show the result of the change at the next check
        setChanged();
    }

    void countItem(ItemStack stack) {
        apply(new WatcherSettings(settings.name(), settings.strand(), true, settings.amount(), stack, settings.message()));
    }

    // ---- The line it watches ----

    @Nullable
    private PipeBlockEntity pipe() {
        for (Direction d : Direction.values()) {
            BlockPos p = worldPosition.relative(d);
            if (level != null && level.isLoaded(p) && level.getBlockEntity(p) instanceof PipeBlockEntity be && be.typeMask() != 0) {
                return be;
            }
        }
        return null;
    }

    private int strand(PipeBlockEntity pipe) {
        int s = settings.strand();
        return s >= 0 && pipe.has(PipeType.byIndex(s)) ? s : pipe.types().get(0).ordinal();
    }

    public void open(ServerPlayer player) {
        PipeBlockEntity pipe = pipe();
        check(false);
        PacketDistributor.sendToPlayer(player, new Packets.OpenWatcher(worldPosition, settings, pipe == null ? 0 : pipe.typeMask(), wrong, status));
    }

    public void tick() {
        if (level != null && (level.getGameTime() + worldPosition.hashCode()) % CHECK_TICKS == 0) {
            check(true);
        }
    }

    /** What's wrong right now, or null. Always updates the status line; may raise or clear the alarm. */
    public void check(boolean act) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        PipeBlockEntity pipe = pipe();
        PipeNetwork net = pipe == null ? null : NetworkManager.get(server).networkAt(pipe.getBlockPos(), strand(pipe));
        Component problem = null;
        if (pipe == null) {
            status = Component.translatable("gui.grimpipes.watcher.status.no_pipe");
        } else if (net == null) {
            return; // the line is being rebuilt: look again next time
        } else if (settings.low()) {
            if (settings.item().isEmpty()) {
                status = Component.translatable("gui.grimpipes.watcher.status.no_item");
            } else {
                long have = count(net);
                status = Component.translatable("gui.grimpipes.watcher.status.count", have, settings.amount(), settings.item().getHoverName());
                problem = have < settings.amount()
                        ? Component.translatable("message.grimpipes.watcher.low", settings.item().getHoverName(), have, settings.amount()) : null;
            }
        } else {
            LineReport.End stuck = stuck(net);
            status = Component.translatable("gui.grimpipes.watcher.status.fine");
            if (stuck != null) {
                BlockPos t = stuck.end().target();
                String key = stuck.status() == Status.FULL ? "gui.grimpipes.line.status.outputs_full" : stuck.status().key();
                status = problem = Component.translatable("message.grimpipes.watcher.stuck", Component.translatable(key), t.getX(), t.getY(), t.getZ());
            }
        }
        wrong = problem != null;
        if (!act) {
            return;
        }
        if ((problem != null) == alert()) {
            disagree = 0;
        } else if (++disagree >= AGREE) {
            disagree = 0;
            setAlert(server, problem);
        }
    }

    /** The first Input end that can't get rid of what it holds. Waiting on purpose (redstone, limits) doesn't count. */
    @Nullable
    private static LineReport.End stuck(PipeNetwork net) {
        for (LineReport.End e : LineReport.of(net)) {
            if (e.end().isInput() && (e.status() == Status.FULL || e.status() == Status.REFUSED || e.status() == Status.NO_OUTPUT
                    || e.status() == Status.UNLOADED)) {
                return e;
            }
        }
        return null;
    }

    /** How much of the item (or buckets of the fluid in it) all blocks on the line hold together. */
    private long count(PipeNetwork net) {
        Optional<FluidStack> fluid = net.type().carries(ResourceKind.FLUID) ? FluidUtil.getFluidContained(settings.item()) : Optional.empty();
        Set<GlobalPos> seen = new HashSet<>();
        long total = 0;
        for (PipeNetwork part : net.linked()) {
            for (List<Endpoint> ends : List.of(part.inputs(), part.ownOutputs())) {
                for (Endpoint e : ends) {
                    if (!seen.add(GlobalPos.of(e.level().dimension(), e.target()))) {
                        continue;
                    }
                    if (fluid.isPresent()) {
                        IFluidHandler h = e.fluids();
                        for (int t = 0; h != null && t < h.getTanks(); t++) {
                            FluidStack in = h.getFluidInTank(t);
                            total += FluidStack.isSameFluid(in, fluid.get()) ? in.getAmount() : 0;
                        }
                        continue;
                    }
                    IItemHandler h = net.type().carries(ResourceKind.ITEM) ? e.items() : null;
                    for (int s = 0; h != null && s < h.getSlots(); s++) {
                        ItemStack in = h.getStackInSlot(s);
                        total += matches(in) ? in.getCount() : 0;
                    }
                }
            }
        }
        return fluid.isPresent() ? total / 1000 : total;
    }

    private boolean matches(ItemStack in) {
        if (in.isEmpty()) {
            return false;
        }
        return settings.item().getItem() instanceof com.xtri6.grimpipes.item.TagFilterItem
                ? com.xtri6.grimpipes.item.TagFilterItem.matches(settings.item(), in) : ItemStack.isSameItem(in, settings.item());
    }

    private void setAlert(ServerLevel server, @Nullable Component problem) {
        boolean on = problem != null;
        server.setBlockAndUpdate(worldPosition, getBlockState().setValue(WatcherBlock.LIT, on));
        server.playSound(null, worldPosition, on ? SoundEvents.BELL_RESONATE : SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.6f, 1.2f);
        ServerPlayer player = settings.message() && owner != null ? server.getServer().getPlayerList().getPlayer(owner) : null;
        if (player != null) {
            Component name = settings.name().isEmpty() ? Component.translatable("block.grimpipes.reaper_watcher") : Component.literal(settings.name());
            Component prefix = Component.literal("[").append(name).append("] ").withStyle(on ? ChatFormatting.GOLD : ChatFormatting.GREEN);
            player.sendSystemMessage(Component.empty().append(prefix)
                    .append(on ? problem : Component.translatable("message.grimpipes.watcher.ok")));
        }
    }

    // ---- Save ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("Name", settings.name());
        tag.putInt("Strand", settings.strand());
        tag.putBoolean("Low", settings.low());
        tag.putInt("Amount", settings.amount());
        if (!settings.item().isEmpty()) {
            tag.put("Item", settings.item().save(registries));
        }
        tag.putBoolean("Message", settings.message());
        if (owner != null) {
            tag.putUUID("Owner", owner);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Amount")) {
            settings = new WatcherSettings(tag.getString("Name"), tag.getInt("Strand"), tag.getBoolean("Low"), tag.getInt("Amount"),
                    ItemStack.parseOptional(registries, tag.getCompound("Item")), tag.getBoolean("Message"));
        }
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
    }
}
