package com.xtri6.grimpipes.packet;

import com.xtri6.grimpipes.GrimPipes;
import com.xtri6.grimpipes.block.PipeBlock;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.block.SavedFilter;
import com.xtri6.grimpipes.block.WatcherBlockEntity;
import com.xtri6.grimpipes.block.WatcherSettings;
import com.xtri6.grimpipes.item.TagFilterItem;
import com.xtri6.grimpipes.menu.EndMenu;
import com.xtri6.grimpipes.network.Deeds;
import com.xtri6.grimpipes.network.Endpoint;
import com.xtri6.grimpipes.network.LineReport;
import com.xtri6.grimpipes.network.NetworkManager;
import com.xtri6.grimpipes.network.PipeNetwork;
import com.xtri6.grimpipes.pipe.PipeType;
import com.xtri6.grimpipes.pipe.ResourceKind;
import com.xtri6.grimpipes.pipe.SyncedRates;

import java.util.List;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The few small packets the mod sends. Everything else rides on vanilla menus and block updates. */
public final class Packets {
    private Packets() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GrimPipes.MODID, path);
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(Packets::onRegister);
    }

    private static void onRegister(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("3");
        r.playToServer(OpenEnd.TYPE, OpenEnd.CODEC, Packets::handleOpenEnd);
        r.playToServer(ToggleEnd.TYPE, ToggleEnd.CODEC, Packets::handleToggleEnd);
        r.playToServer(SetTagFilter.TYPE, SetTagFilter.CODEC, Packets::handleSetTagFilter);
        r.playToServer(SetFilterEntry.TYPE, SetFilterEntry.CODEC, Packets::handleSetFilterEntry);
        r.playToServer(ApplyFilter.TYPE, ApplyFilter.CODEC, Packets::handleApplyFilter);
        r.playToServer(SetNumber.TYPE, SetNumber.CODEC, Packets::handleSetNumber);
        r.playToServer(SaveWatcher.TYPE, SaveWatcher.CODEC, Packets::handleSaveWatcher);
        r.playToClient(OpenWatcher.TYPE, OpenWatcher.CODEC, (msg, ctx) -> com.xtri6.grimpipes.client.ClientHooks.openWatcher(msg));
        r.playToServer(AskLine.TYPE, AskLine.CODEC, Packets::handleAskLine);
        r.playToClient(LineInfo.TYPE, LineInfo.CODEC, (msg, ctx) -> com.xtri6.grimpipes.client.ClientHooks.showLine(msg));
        r.playToClient(Rates.TYPE, Rates.CODEC, (msg, ctx) -> SyncedRates.apply(msg.values()));
    }

    // ---- Open one end's screen from the all-sides overview ----

    public record OpenEnd(BlockPos pos, int strand, int dir) implements CustomPacketPayload {
        public static final Type<OpenEnd> TYPE = new Type<>(id("open_end"));
        public static final StreamCodec<ByteBuf, OpenEnd> CODEC = StreamCodec.of(
                (buf, m) -> {
                    BlockPos.STREAM_CODEC.encode(buf, m.pos());
                    ByteBufCodecs.VAR_INT.encode(buf, m.strand());
                    ByteBufCodecs.VAR_INT.encode(buf, m.dir());
                },
                buf -> new OpenEnd(BlockPos.STREAM_CODEC.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The pipe a player may configure from a packet: loaded, close by, and actually holding that strand. */
    private static PipeBlockEntity reachablePipe(ServerPlayer player, BlockPos pos, int type) {
        if (!player.level().isLoaded(pos) || player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64) {
            return null;
        }
        if (player.level().getBlockEntity(pos) instanceof PipeBlockEntity be && be.has(PipeType.byIndex(type))) {
            return be;
        }
        return null;
    }

    private static void handleOpenEnd(OpenEnd msg, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player && msg.strand() >= 0 && msg.strand() < PipeType.COUNT) {
            PipeBlockEntity be = reachablePipe(player, msg.pos(), msg.strand());
            if (be != null) {
                PipeBlock.openEnd(player, be, PipeType.byIndex(msg.strand()), Direction.from3DDataValue(msg.dir()));
            }
        }
    }

    // ---- Flip an end between Input and Output from the overview ----

    public record ToggleEnd(BlockPos pos, int strand, int dir) implements CustomPacketPayload {
        public static final Type<ToggleEnd> TYPE = new Type<>(id("toggle_end"));
        public static final StreamCodec<ByteBuf, ToggleEnd> CODEC = StreamCodec.of(
                (buf, m) -> {
                    BlockPos.STREAM_CODEC.encode(buf, m.pos());
                    ByteBufCodecs.VAR_INT.encode(buf, m.strand());
                    ByteBufCodecs.VAR_INT.encode(buf, m.dir());
                },
                buf -> new ToggleEnd(BlockPos.STREAM_CODEC.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static void handleToggleEnd(ToggleEnd msg, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player && msg.strand() >= 0 && msg.strand() < PipeType.COUNT) {
            PipeBlockEntity be = reachablePipe(player, msg.pos(), msg.strand());
            if (be != null) {
                PipeBlock.toggleEnd(be, player, msg.strand(), Direction.from3DDataValue(msg.dir()));
            }
        }
    }

    // ---- Save the rules typed into a Tag Filter ----

    public record SetTagFilter(boolean mainHand, String text) implements CustomPacketPayload {
        public static final Type<SetTagFilter> TYPE = new Type<>(id("set_tag_filter"));
        public static final StreamCodec<ByteBuf, SetTagFilter> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, SetTagFilter::mainHand, ByteBufCodecs.stringUtf8(TagFilterItem.MAX_LENGTH), SetTagFilter::text,
                SetTagFilter::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static void handleSetTagFilter(SetTagFilter msg, IPayloadContext ctx) {
        ItemStack held = ctx.player().getItemInHand(msg.mainHand() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
        if (held.getItem() instanceof TagFilterItem) {
            TagFilterItem.setPatterns(held, msg.text());
            if (!TagFilterItem.patterns(held).isEmpty()) {
                Deeds.done(ctx.player(), Deeds.TAG_RULES, 1);
            }
        }
    }

    // ---- An item or fluid dragged from EMI or JEI into a filter slot ----

    public record SetFilterEntry(int containerId, int slot, ItemStack stack) implements CustomPacketPayload {
        public static final Type<SetFilterEntry> TYPE = new Type<>(id("set_filter_entry"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SetFilterEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SetFilterEntry::containerId, ByteBufCodecs.VAR_INT, SetFilterEntry::slot,
                ItemStack.OPTIONAL_STREAM_CODEC, SetFilterEntry::stack, SetFilterEntry::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The end screen this player really has open, or null. */
    private static EndMenu openMenu(IPayloadContext ctx, int containerId) {
        return ctx.player().containerMenu instanceof EndMenu menu && menu.containerId == containerId
                && menu.stillValid(ctx.player()) ? menu : null;
    }

    private static void handleSetFilterEntry(SetFilterEntry msg, IPayloadContext ctx) {
        EndMenu menu = openMenu(ctx, msg.containerId());
        if (menu != null) {
            menu.setFilterEntry(msg.slot(), msg.stack());
        }
    }

    // ---- A number typed into an end screen ----

    public record SetNumber(int containerId, int what, int value) implements CustomPacketPayload {
        public static final Type<SetNumber> TYPE = new Type<>(id("set_number"));
        public static final StreamCodec<ByteBuf, SetNumber> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SetNumber::containerId, ByteBufCodecs.VAR_INT, SetNumber::what,
                ByteBufCodecs.VAR_INT, SetNumber::value, SetNumber::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static void handleSetNumber(SetNumber msg, IPayloadContext ctx) {
        EndMenu menu = openMenu(ctx, msg.containerId());
        if (menu != null) {
            menu.setNumber(msg.what(), msg.value());
        }
    }

    // ---- Reaper Watcher settings ----

    /** Everything the watcher screen shows. {@code strands} is which strand types the pipe next to it holds. */
    public record OpenWatcher(BlockPos pos, WatcherSettings settings, int strands, boolean alert, net.minecraft.network.chat.Component status)
            implements CustomPacketPayload {
        public static final Type<OpenWatcher> TYPE = new Type<>(id("open_watcher"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenWatcher> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, OpenWatcher::pos, WatcherSettings.CODEC, OpenWatcher::settings, ByteBufCodecs.VAR_INT, OpenWatcher::strands,
                ByteBufCodecs.BOOL, OpenWatcher::alert, net.minecraft.network.chat.ComponentSerialization.STREAM_CODEC, OpenWatcher::status,
                OpenWatcher::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SaveWatcher(BlockPos pos, WatcherSettings settings) implements CustomPacketPayload {
        public static final Type<SaveWatcher> TYPE = new Type<>(id("save_watcher"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SaveWatcher> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SaveWatcher::pos, WatcherSettings.CODEC, SaveWatcher::settings, SaveWatcher::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static void handleSaveWatcher(SaveWatcher msg, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player && player.level().isLoaded(msg.pos()) && player.mayBuild()
                && player.distanceToSqr(msg.pos().getCenter()) <= 64
                && player.level().getBlockEntity(msg.pos()) instanceof WatcherBlockEntity watcher) {
            watcher.apply(msg.settings());
        }
    }

    // ---- A saved filter loaded into an end ----

    public record ApplyFilter(int containerId, CompoundTag filter) implements CustomPacketPayload {
        public static final Type<ApplyFilter> TYPE = new Type<>(id("apply_filter"));
        public static final StreamCodec<ByteBuf, ApplyFilter> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ApplyFilter::containerId, ByteBufCodecs.COMPOUND_TAG, ApplyFilter::filter, ApplyFilter::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static void handleApplyFilter(ApplyFilter msg, IPayloadContext ctx) {
        EndMenu menu = openMenu(ctx, msg.containerId());
        SavedFilter filter = menu == null ? null : SavedFilter.fromTag(msg.filter(), ctx.player().registryAccess());
        if (filter != null) {
            menu.applyFilter(filter);
        }
    }

    // ---- The network screen: everything on one line ----

    public record AskLine(BlockPos pos, int strand) implements CustomPacketPayload {
        public static final Type<AskLine> TYPE = new Type<>(id("ask_line"));
        public static final StreamCodec<ByteBuf, AskLine> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, AskLine::pos, ByteBufCodecs.VAR_INT, AskLine::strand, AskLine::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** One end of the line. Rates are per second, one per resource kind. */
    public record LineEnd(net.minecraft.core.GlobalPos pipe, int dir, boolean input, int block, int status, long[] rates) {
        /**
         * Inputs, then outputs; stuck ones first in each group so they are easy to find. The rest goes by place,
         * so rows don't trade places when the line is rebuilt.
         */
        public static final java.util.Comparator<LineEnd> ORDER = java.util.Comparator.comparing((LineEnd e) -> !e.input())
                .thenComparing(e -> !LineReport.Status.byIndex(e.status()).isProblem())
                .thenComparing(e -> e.pipe().dimension().location())
                .thenComparingInt(e -> e.pipe().pos().getX())
                .thenComparingInt(e -> e.pipe().pos().getZ())
                .thenComparingInt(e -> e.pipe().pos().getY())
                .thenComparingInt(LineEnd::dir);

        static final StreamCodec<ByteBuf, LineEnd> CODEC = StreamCodec.of((buf, e) -> {
            net.minecraft.core.GlobalPos.STREAM_CODEC.encode(buf, e.pipe());
            buf.writeByte(e.dir());
            buf.writeBoolean(e.input());
            ByteBufCodecs.VAR_INT.encode(buf, e.block());
            buf.writeByte(e.status());
            for (long r : e.rates()) {
                ByteBufCodecs.VAR_LONG.encode(buf, r);
            }
        }, buf -> {
            net.minecraft.core.GlobalPos pipe = net.minecraft.core.GlobalPos.STREAM_CODEC.decode(buf);
            int dir = buf.readByte();
            boolean input = buf.readBoolean();
            int block = ByteBufCodecs.VAR_INT.decode(buf);
            int status = buf.readByte();
            long[] rates = new long[ResourceKind.values().length];
            for (int i = 0; i < rates.length; i++) {
                rates[i] = ByteBufCodecs.VAR_LONG.decode(buf);
            }
            return new LineEnd(pipe, dir, input, block, status, rates);
        });
    }

    public record LineInfo(BlockPos pos, int strand, int pipes, int totalEnds, boolean cutOff, List<LineEnd> ends)
            implements CustomPacketPayload {
        public static final Type<LineInfo> TYPE = new Type<>(id("line_info"));
        public static final StreamCodec<ByteBuf, LineInfo> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, LineInfo::pos, ByteBufCodecs.VAR_INT, LineInfo::strand, ByteBufCodecs.VAR_INT, LineInfo::pipes,
                ByteBufCodecs.VAR_INT, LineInfo::totalEnds, ByteBufCodecs.BOOL, LineInfo::cutOff,
                LineEnd.CODEC.apply(ByteBufCodecs.list(LineReport.MAX_ENDS)), LineInfo::ends, LineInfo::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** What the network screen shows for one strand of a pipe, or null while its network is being rebuilt. */
    public static LineInfo lineInfo(PipeBlockEntity be, int strand) {
        if (!(be.getLevel() instanceof ServerLevel level)) {
            return null;
        }
        PipeNetwork net = NetworkManager.get(level).networkAt(be.getBlockPos(), strand);
        if (net == null) {
            return null;
        }
        int pipes = 0;
        int ends = 0;
        for (PipeNetwork part : net.linked()) {
            pipes += part.members().size();
            ends += part.inputs().size() + part.ownOutputs().size();
        }
        List<LineEnd> out = new java.util.ArrayList<>();
        for (LineReport.End e : LineReport.of(net)) {
            Endpoint p = e.end();
            int block = p.targetLoaded() ? Block.getId(p.level().getBlockState(p.target())) : 0;
            out.add(new LineEnd(GlobalPos.of(p.level().dimension(), p.pipe().getBlockPos()), p.side().get3DDataValue(),
                    p.isInput(), block, e.status().ordinal(), e.rates()));
        }
        return new LineInfo(be.getBlockPos(), strand, pipes, ends, net.isCutOff(), out);
    }

    /** Last time each player got a report, so nobody can make the server work them out nonstop. */
    private static final java.util.Map<java.util.UUID, Integer> LAST_ASKED = new java.util.HashMap<>();

    private static void handleAskLine(AskLine msg, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player) || msg.strand() < 0 || msg.strand() >= PipeType.COUNT) {
            return;
        }
        int now = player.server.getTickCount();
        Integer last = LAST_ASKED.get(player.getUUID());
        if (last != null && now >= last && now - last < 5) {
            return;
        }
        LAST_ASKED.put(player.getUUID(), now);
        PipeBlockEntity be = reachablePipe(player, msg.pos(), msg.strand());
        LineInfo info = be == null ? null : lineInfo(be, msg.strand());
        if (info != null) {
            PacketDistributor.sendToPlayer(player, info);
            Deeds.done(player, Deeds.INSPECT, 1);
        }
    }

    // ---- Server speeds, so screens and tooltips show the server's numbers ----

    public record Rates(int[] values) implements CustomPacketPayload {
        public static final Type<Rates> TYPE = new Type<>(id("rates"));
        public static final StreamCodec<ByteBuf, Rates> CODEC = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(64))
                .map(list -> new Rates(list.stream().mapToInt(Integer::intValue).toArray()),
                        r -> java.util.Arrays.stream(r.values()).boxed().toList());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static Rates currentRates() {
        return new Rates(SyncedRates.fromConfig());
    }

    public static void sendRates(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, currentRates());
    }

    public static void sendRatesToAll() {
        PacketDistributor.sendToAllPlayers(currentRates());
    }
}
