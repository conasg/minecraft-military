package com.conasg.modernwarfare.mc.cctv;

import com.conasg.modernwarfare.core.comms.FieldPower;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.comms.CommsWorldRegistry;
import com.conasg.modernwarfare.mc.network.ControlSessions;
import com.conasg.modernwarfare.mc.network.ModernWarfareNetwork;
import com.conasg.modernwarfare.mc.team.TeamManager;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/** Messages behind the camera naming box and the CCTV screen's controls. */
public final class CctvNetwork {

    private CctvNetwork() {
    }

    /**
     * Server to client: open the naming box.
     *
     * @param battery percent left, or {@link FeedPayloads.Status#NONE} for a camera without a battery
     * @param signal  percent of its radio signal reaching base
     */
    public record OpenNaming(BlockPos camera, String name, String group, List<String> groups, int battery, int signal)
            implements CustomPacketPayload {
        public static final Type<OpenNaming> TYPE = new Type<>(ModernWarfare.id("open_camera_naming"));
        static final StreamCodec<RegistryFriendlyByteBuf, OpenNaming> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, OpenNaming::camera,
                ByteBufCodecs.STRING_UTF8, OpenNaming::name,
                ByteBufCodecs.STRING_UTF8, OpenNaming::group,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), OpenNaming::groups,
                ByteBufCodecs.VAR_INT, OpenNaming::battery,
                ByteBufCodecs.VAR_INT, OpenNaming::signal,
                OpenNaming::new);

        @Override
        public Type<OpenNaming> type() {
            return TYPE;
        }
    }

    /** Client to server: name a camera. */
    public record Rename(BlockPos camera, String name, String group) implements CustomPacketPayload {
        public static final Type<Rename> TYPE = new Type<>(ModernWarfare.id("rename_camera"));
        static final StreamCodec<RegistryFriendlyByteBuf, Rename> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Rename::camera,
                ByteBufCodecs.stringUtf8(64), Rename::name,
                ByteBufCodecs.stringUtf8(64), Rename::group,
                Rename::new);

        @Override
        public Type<Rename> type() {
            return TYPE;
        }
    }

    /** Server to client: open a screen's controls with a cell selected. */
    public record OpenScreen(BlockPos screen, int cell) implements CustomPacketPayload {
        public static final Type<OpenScreen> TYPE = new Type<>(ModernWarfare.id("open_cctv"));
        static final StreamCodec<RegistryFriendlyByteBuf, OpenScreen> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, OpenScreen::screen,
                ByteBufCodecs.VAR_INT, OpenScreen::cell,
                OpenScreen::new);

        @Override
        public Type<OpenScreen> type() {
            return TYPE;
        }
    }

    /** Client to server: change what a screen shows. */
    public record Edit(BlockPos screen, int action, int number, long camera, String group)
            implements CustomPacketPayload {
        private static final int SPLIT = 0;
        private static final int ASSIGN = 1;
        private static final int CLEAR = 2;
        private static final int GROUP = 3;

        public static final Type<Edit> TYPE = new Type<>(ModernWarfare.id("edit_cctv"));
        static final StreamCodec<RegistryFriendlyByteBuf, Edit> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Edit::screen,
                ByteBufCodecs.VAR_INT, Edit::action,
                ByteBufCodecs.VAR_INT, Edit::number,
                ByteBufCodecs.LONG, Edit::camera,
                ByteBufCodecs.stringUtf8(64), Edit::group,
                Edit::new);

        public static Edit split(BlockPos screen, int cells) {
            return new Edit(screen, SPLIT, cells, 0L, "");
        }

        public static Edit assign(BlockPos screen, int cell, long camera) {
            return new Edit(screen, ASSIGN, cell, camera, "");
        }

        public static Edit clear(BlockPos screen, int cell) {
            return new Edit(screen, CLEAR, cell, 0L, "");
        }

        public static Edit showGroup(BlockPos screen, String group) {
            return new Edit(screen, GROUP, 0, 0L, group);
        }

        @Override
        public Type<Edit> type() {
            return TYPE;
        }
    }

    /** Client to server: steer a camera shown on a screen. What the numbers mean depends on the action. */
    public record Steer(BlockPos screen, BlockPos camera, int action, float a, float b, float c)
            implements CustomPacketPayload {
        static final int TAKE = 0;
        static final int RELEASE = 1;
        static final int HOLD = 2;
        static final int LOOK = 3;
        static final int ZOOM = 4;
        static final int THERMAL = 5;

        public static final Type<Steer> TYPE = new Type<>(ModernWarfare.id("steer_camera"));
        static final StreamCodec<RegistryFriendlyByteBuf, Steer> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Steer::screen,
                BlockPos.STREAM_CODEC, Steer::camera,
                ByteBufCodecs.VAR_INT, Steer::action,
                ByteBufCodecs.FLOAT, Steer::a,
                ByteBufCodecs.FLOAT, Steer::b,
                ByteBufCodecs.FLOAT, Steer::c,
                Steer::new);

        public static Steer take(BlockPos screen, BlockPos camera) {
            return new Steer(screen, camera, TAKE, 0, 0, 0);
        }

        public static Steer release(BlockPos screen, BlockPos camera) {
            return new Steer(screen, camera, RELEASE, 0, 0, 0);
        }

        /** Holds the controls over; see {@link com.conasg.modernwarfare.core.cctv.CameraDrive#hold}. */
        public static Steer hold(BlockPos screen, BlockPos camera, float pan, float tilt, float zoom) {
            return new Steer(screen, camera, HOLD, pan, tilt, zoom);
        }

        public static Steer look(BlockPos screen, BlockPos camera, double yaw, double pitch) {
            return new Steer(screen, camera, LOOK, (float) yaw, (float) pitch, 0);
        }

        public static Steer zoom(BlockPos screen, BlockPos camera, double fov) {
            return new Steer(screen, camera, ZOOM, (float) fov, 0, 0);
        }

        /** Switches between daylight and thermal. Nobody else may have control of it. */
        public static Steer thermal(BlockPos screen, BlockPos camera) {
            return new Steer(screen, camera, THERMAL, 0, 0, 0);
        }

        @Override
        public Type<Steer> type() {
            return TYPE;
        }
    }

    public static void register() {
        CameraControl.register();
        PayloadTypeRegistry.serverboundPlay().register(Steer.TYPE, Steer.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Steer.TYPE, (p, ctx) -> CameraControl.handle(ctx.player(), p));
        PayloadTypeRegistry.clientboundPlay().register(OpenNaming.TYPE, OpenNaming.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenScreen.TYPE, OpenScreen.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Rename.TYPE, Rename.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Edit.TYPE, Edit.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Rename.TYPE, (p, ctx) -> rename(ctx.player(), p));
        ServerPlayNetworking.registerGlobalReceiver(Edit.TYPE, (p, ctx) -> edit(ctx.player(), p));
    }

    static void openNaming(ServerPlayer player, SecurityCameraBlockEntity camera) {
        BlockPos pos = camera.getBlockPos();
        if (ControlSessions.authorize(player, pos, ControlSessions.ScreenKind.CAMERA)) {
            boolean field = camera instanceof FieldCameraBlockEntity;
            int battery = camera instanceof FieldCameraBlockEntity f
                    ? (int) Math.round(f.charge() / FieldPower.CAPACITY * 100.0) : FeedPayloads.Status.NONE;
            int signal = !field ? FeedPayloads.Status.NONE : (int) Math.round(100.0
                    * CommsWorldRegistry.signalToBase(player.level(), camera.teamId(), pos));
            ModernWarfareNetwork.sendToPlayer(player, new OpenNaming(pos, camera.callsign(), camera.group(),
                    CameraRegistry.get(player.level()).groupsOf(TeamManager.teamIdOf(player)), battery, signal));
        }
    }

    static void openScreen(ServerPlayer player, CctvMonitorBlockEntity screen, int cell) {
        BlockPos pos = screen.getBlockPos();
        if (ControlSessions.authorize(player, pos, ControlSessions.ScreenKind.CCTV)) {
            screen.setTeamId(TeamManager.teamIdOf(player)); // It hears the field cameras of whoever uses it.
            ModernWarfareNetwork.sendToPlayer(player, new OpenScreen(pos, Math.max(0, cell)));
        }
    }

    /** Whoever can reach a camera can take it over: naming it also makes it theirs. */
    static void rename(ServerPlayer player, Rename p) {
        if (ControlSessions.allows(player, p.camera, ControlSessions.ScreenKind.CAMERA)
                && player.level().getBlockEntity(p.camera) instanceof SecurityCameraBlockEntity camera) {
            camera.setTeamId(TeamManager.teamIdOf(player));
            camera.rename(p.name, p.group);
        }
    }

    static void edit(ServerPlayer player, Edit p) {
        if (!ControlSessions.allows(player, p.screen, ControlSessions.ScreenKind.CCTV)
                || !(player.level().getBlockEntity(p.screen) instanceof CctvMonitorBlockEntity screen)) {
            return;
        }
        switch (p.action) {
            case Edit.SPLIT -> screen.setSize(p.number);
            case Edit.ASSIGN -> screen.assign(p.number, p.camera);
            case Edit.CLEAR -> screen.clearCell(p.number);
            case Edit.GROUP -> screen.followGroup(p.group);
            default -> {
            }
        }
    }
}
