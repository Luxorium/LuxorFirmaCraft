/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.dries007.tfc.fabric.rotation.AxleNode;
import net.dries007.tfc.fabric.rotation.Node;
import net.dries007.tfc.fabric.rotation.Rotation;
import net.dries007.tfc.fabric.rotation.RotationNetworkManager;
import net.dries007.tfc.fabric.rotation.SourceNode;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Wood machine registration and the original source-and-node rotation graph. */
final class Mechanical
{
    enum Kind { AXLE, BLADED, ENCASED, CLUTCH, GEARBOX, WHEEL }
    private static BlockEntityType<Data> axleType, bladedType, encasedType, clutchType, gearboxType, wheelType;
    static BlockEntityType<MechanicalWindmill.Data> windmillType;
    static void register(Iterable<String> woods)
    {
        List<Block> axles = new ArrayList<>(), bladed = new ArrayList<>(), encased = new ArrayList<>(), clutches = new ArrayList<>(), gearboxes = new ArrayList<>(), wheels = new ArrayList<>(), windmills = new ArrayList<>();
        for (String wood : woods)
        {
            axles.add(LFC.block("wood/axle/" + wood, MechanicalAxle.Shaft::new));
            bladed.add(LFC.block("wood/bladed_axle/" + wood, p -> new MechanicalAxle.Shaft(p, Kind.BLADED)));
            encased.add(LFC.block("wood/encased_axle/" + wood, MechanicalAxle.Encased::new));
            clutches.add(LFC.block("wood/clutch/" + wood, MechanicalAxle.Clutch::new));
            gearboxes.add(LFC.block("wood/gear_box/" + wood, MechanicalGearbox::new));
            wheels.add(LFC.block("wood/water_wheel/" + wood, MechanicalWheel::new));
            windmills.add(LFC.block("wood/windmill/" + wood, p -> new MechanicalWindmill(p, wood)));
        }
        for (Block block : axles) FlammableBlockRegistry.getDefaultInstance().add(block, 5, 5);
        for (Block block : bladed) FlammableBlockRegistry.getDefaultInstance().add(block, 5, 5);
        for (Block block : encased) FlammableBlockRegistry.getDefaultInstance().add(block, 5, 5);
        for (Block block : clutches) FlammableBlockRegistry.getDefaultInstance().add(block, 5, 5);
        LFC.item("lattice_windmill_blade", MechanicalBlade::new);
        LFC.item("rustic_windmill_blade", MechanicalBlade::new);
        for (net.minecraft.world.item.DyeColor color : net.minecraft.world.item.DyeColor.values())
            LFC.item("windmill_blade/" + color.getSerializedName(), MechanicalBlade::new);
        windmillType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("windmill"),
            FabricBlockEntityTypeBuilder.create(MechanicalWindmill.Data::new, windmills.toArray(Block[]::new)).build());
        axleType = type("axle", Kind.AXLE, axles);
        bladedType = type("bladed_axle", Kind.BLADED, bladed);
        encasedType = type("encased_axle", Kind.ENCASED, encased);
        clutchType = type("clutch", Kind.CLUTCH, clutches);
        gearboxType = type("gear_box", Kind.GEARBOX, gearboxes);
        wheelType = type("water_wheel", Kind.WHEEL, wheels);
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            for (BlockEntity entity : chunk.getBlockEntities().values()) if (entity instanceof MechanicalPart part) part.mechanicalUnload();
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (ServerLevel world : server.getAllLevels()) RotationNetworkManager.removeLevel(world);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            for (ServerLevel world : server.getAllLevels()) RotationNetworkManager.removeLevel(world);
        });
    }
    private static BlockEntityType<Data> type(String name, Kind kind, List<Block> blocks)
    {
        return Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id(name),
            FabricBlockEntityTypeBuilder.create((pos, state) -> new Data(typeFor(kind), kind, pos, state), blocks.toArray(Block[]::new)).build());
    }
    static BlockEntityType<Data> typeFor(Kind kind)
    {
        return switch (kind) { case AXLE -> axleType; case BLADED -> bladedType; case ENCASED -> encasedType; case CLUTCH -> clutchType; case GEARBOX -> gearboxType; case WHEEL -> wheelType; };
    }
    /** Returns the rotation supplied by the adjacent network in an outgoing direction. */
    static Rotation rotationFrom(ServerLevel level, BlockPos consumer, Direction towardSource)
    {
        BlockPos adjacent = consumer.relative(towardSource);
        if (!level.hasChunkAt(adjacent)) return null;
        Node node = RotationNetworkManager.get(level).getNode(adjacent);
        Direction towardConsumer = towardSource.getOpposite();
        if (node == null || !node.isConnectedToNetwork() || !node.connections().contains(towardConsumer) || node.source() == towardConsumer) return null;
        return node.rotation(towardConsumer);
    }
    static final class Data extends BlockEntity implements MechanicalPart
    {
        private final Kind kind;
        private Node node;
        private boolean registered, invalid;
        private float visualAngle, visualSpeed;
        private long visualTick;
        private boolean visualConnected;
        float angle, speed, targetSpeed;
        boolean obstructed;
        Data(BlockEntityType<?> type, Kind kind, BlockPos pos, BlockState state)
        {
            super(type, pos, state); this.kind = kind; node = createNode(state);
        }
        private Node createNode(BlockState state)
        {
            if (kind == Kind.WHEEL)
            {
                Direction.Axis axis = state.getValue(MechanicalWheel.AXIS);
                return new SourceNode(worldPosition, Node.ofAxis(axis), Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE), speed) {};
            }
            if (kind == Kind.GEARBOX)
            {
                EnumSet<Direction> faces = EnumSet.noneOf(Direction.class);
                for (Direction d : Direction.values()) if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d))) faces.add(d);
                return new Node(worldPosition, faces) {
                    @Override public Rotation rotation(Rotation incoming, Direction from, Direction exit)
                    {
                        if (from.getAxis() == exit.getAxis()) return Rotation.of(incoming, incoming.direction().getOpposite());
                        return Rotation.of(incoming, from == incoming.direction() ? exit.getOpposite() : exit);
                    }
                };
            }
            EnumSet<Direction> faces = kind == Kind.CLUTCH && state.getValue(MechanicalAxle.POWERED)
                ? EnumSet.noneOf(Direction.class) : Node.ofAxis(state.getValue(MechanicalAxle.AXIS));
            return new AxleNode(worldPosition, faces) {
                @Override protected void onInvalidConnection() { invalid = true; if (level instanceof ServerLevel server) server.scheduleTick(worldPosition, getBlockState().getBlock(), 4); }
            };
        }
        void reconfigure(BlockState state)
        {
            mechanicalUnload(); node = createNode(state); mechanicalLoad();
        }
        @Override public Node mechanicalNode() { return node; }
        @Override public void mechanicalLoad()
        {
            if (registered || invalid || !(level instanceof ServerLevel server)) return;
            boolean accepted = node instanceof SourceNode source ? RotationNetworkManager.get(server).addSource(source) : RotationNetworkManager.get(server).add(node);
            if (accepted) registered = true;
            else { invalid = true; server.scheduleTick(worldPosition, getBlockState().getBlock(), 4); }
        }
        @Override public void mechanicalUnload()
        {
            if (registered && level instanceof ServerLevel server) RotationNetworkManager.get(server).remove(node);
            registered = false;
        }
        @Override public void setRemoved() { mechanicalUnload(); super.setRemoved(); }
        static void tick(net.minecraft.world.level.Level world, BlockPos pos, BlockState state, Data data)
        {
            if (!(world instanceof ServerLevel server)) return;
            if (data.invalid) { server.scheduleTick(pos, state.getBlock(), 1); return; }
            data.mechanicalLoad();
            if (data.kind == Kind.WHEEL && data.node instanceof SourceNode source)
            {
                if (server.getGameTime() % 40 == 0)
                {
                    Float flow = MechanicalWheel.flow(server, pos, state.getValue(MechanicalWheel.AXIS));
                    data.obstructed = flow == null;
                    if (flow != null) data.targetSpeed = flow * MechanicalWheel.MAX_SPEED / 10f;
                    data.setChanged();
                }
                Rotation.Tickable rotation = source.rotation();
                rotation.tick();
                float target = data.obstructed ? 0 : data.targetSpeed;
                float current = rotation.speed(), step = MechanicalWheel.MAX_SPEED / 400f;
                rotation.setSpeed(target > current ? Math.min(target, current + step) : Math.max(target, current - step));
                data.angle = rotation.angle(); data.speed = rotation.speed();
                if (server.getGameTime() % 40 == 0) data.setChanged();
            }
            if (data.kind == Kind.WHEEL || data.kind == Kind.AXLE || data.kind == Kind.BLADED) data.syncVisual(server, state);
        }
        private void syncVisual(ServerLevel server, BlockState state)
        {
            Rotation rotation = registered && node.isConnectedToNetwork() ? node.rotation() : null;
            boolean connected = rotation != null;
            long now = server.getGameTime();
            boolean send = connected != visualConnected || (connected && now - visualTick >= 10);
            if (!send) return;
            visualConnected = connected;
            visualAngle = Rotation.angle(rotation, 0);
            visualSpeed = rotation == null ? 0 : rotation.direction().getAxisDirection().getStep() * rotation.speed();
            if (!Float.isFinite(visualAngle) || !Float.isFinite(visualSpeed)) { visualAngle = 0; visualSpeed = 0; }
            visualTick = now;
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
        float visualAngle(float partial)
        {
            if (level == null || !visualConnected) return 0;
            float elapsed = Math.clamp(level.getGameTime() - visualTick + partial, 0f, 30f);
            return (float) Math.IEEEremainder(visualAngle + visualSpeed * elapsed, 2 * Math.PI);
        }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
        @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveCustomOnly(registries); }
        float inspectionSpeed() { return visualConnected ? Math.abs(visualSpeed) : 0; }
        boolean invalid() { return invalid; }
        @Override protected void saveAdditional(ValueOutput out)
        { super.saveAdditional(out); out.putBoolean("invalid", invalid); out.putFloat("rtAngle", angle); out.putFloat("rtSpeed", speed); out.putFloat("targetSpeed", targetSpeed); out.putBoolean("obstructed", obstructed); out.putBoolean("visualConnected", visualConnected); out.putFloat("visualAngle", visualAngle); out.putFloat("visualSpeed", visualSpeed); out.putLong("visualTick", visualTick); }
        @Override protected void loadAdditional(ValueInput in)
        {
            super.loadAdditional(in); invalid = in.getBooleanOr("invalid", false); angle = in.getFloatOr("rtAngle", 0); speed = in.getFloatOr("rtSpeed", 0);
            targetSpeed = in.getFloatOr("targetSpeed", 0); obstructed = in.getBooleanOr("obstructed", false);
            visualConnected = in.getBooleanOr("visualConnected", false); visualAngle = in.getFloatOr("visualAngle", 0); visualSpeed = in.getFloatOr("visualSpeed", 0); visualTick = in.getLongOr("visualTick", 0);
            if (node instanceof SourceNode source) source.rotation().set(angle, speed);
        }
    }
    private Mechanical() {}
}
