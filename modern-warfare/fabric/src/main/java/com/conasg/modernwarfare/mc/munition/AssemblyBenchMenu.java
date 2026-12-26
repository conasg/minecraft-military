package com.conasg.modernwarfare.mc.munition;

import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.TransponderItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Dynamic, flow-based Container Menu for the Assembly Bench.
 *
 * <p>Rather than scattering fixed per-module slots across the screen (leaving dead grey holes),
 * module slots {@code SLOT_MOD_START .. SLOT_MOD_START + MAX_MODULE_BAYS - 1} dynamically bind
 * left-to-right to the exact {@link ModuleBay}s supported by the currently loaded airframe.
 * Unusable warhead and module slots return {@code isActive() == false} and are never drawn.
 */
public final class AssemblyBenchMenu extends AbstractContainerMenu {

    /** Typed subsystem bay that can be dynamically bound to any bench module slot. */
    public enum ModuleBay {
        ECCM("ECM", "ECCM Bay", "Install ECCM Hardening Module (~85% jam resist)", false),
        STEALTH("STL", "Stealth Bay", "Install RAM Stealth Coating (-70% RCS)", false),
        CHAFF("CHF", "Countermeasure Bay", "Install Chaff Dispenser Module", false),
        MARV("MRV", "Reentry Bay", "Install MaRV Evasion Module", false),
        COMMS("LNK", "Comms Link Bay", "Install Radio Datalink (850m) or SATCOM Uplink (Global)", true),
        THERMAL("FLR", "Thermal Optics Bay", "Install Thermal Optics Module (toggleable B&W FLIR camera)", true),
        IFF("IFF", "IFF Transponder Bay", "Insert IFF Transponder so friendly air defences ignore this unit", true);

        private final String shortLabel;
        private final String title;
        private final String hint;
        private final boolean accentCyan;

        ModuleBay(String shortLabel, String title, String hint, boolean accentCyan) {
            this.shortLabel = shortLabel;
            this.title = title;
            this.hint = hint;
            this.accentCyan = accentCyan;
        }

        public String shortLabel() {
            return shortLabel;
        }

        public String title() {
            return title;
        }

        public String hint() {
            return hint;
        }

        public boolean accentCyan() {
            return accentCyan;
        }

        public boolean accepts(ItemStack stack) {
            return switch (this) {
                case ECCM -> MunitionModuleKind.fromStack(stack) == MunitionModuleKind.ECCM;
                case STEALTH -> MunitionModuleKind.fromStack(stack) == MunitionModuleKind.STEALTH;
                case CHAFF -> MunitionModuleKind.fromStack(stack) == MunitionModuleKind.CHAFF;
                case MARV -> MunitionModuleKind.fromStack(stack) == MunitionModuleKind.MARV;
                case COMMS -> CommsLinkKind.fromModuleStack(stack) != null;
                case THERMAL -> MunitionModuleKind.fromStack(stack) == MunitionModuleKind.THERMAL;
                case IFF -> stack.getItem() instanceof TransponderItem;
            };
        }

        public ItemStack unpack(MunitionConfig cfg) {
            return switch (this) {
                case ECCM -> cfg.eccm() ? new ItemStack(ModernWarfareRegistries.MOD_ECCM) : ItemStack.EMPTY;
                case STEALTH -> cfg.stealth() ? new ItemStack(ModernWarfareRegistries.MOD_STEALTH) : ItemStack.EMPTY;
                case CHAFF -> cfg.chaff() ? new ItemStack(ModernWarfareRegistries.MOD_CHAFF) : ItemStack.EMPTY;
                case MARV -> cfg.marv() ? new ItemStack(ModernWarfareRegistries.MOD_MARV) : ItemStack.EMPTY;
                case COMMS -> cfg.comms().item() != null ? new ItemStack(cfg.comms().item()) : ItemStack.EMPTY;
                case THERMAL -> cfg.thermal() ? new ItemStack(ModernWarfareRegistries.MOD_THERMAL_OPTICS) : ItemStack.EMPTY;
                case IFF -> {
                    if (!cfg.hasIff()) {
                        yield ItemStack.EMPTY;
                    }
                    ItemStack card = new ItemStack(ModernWarfareRegistries.TRANSPONDER);
                    if (!TransponderItem.TEAM_IFF_MARKER.equals(cfg.iffCode()) && !cfg.iffCode().startsWith("t_")) {
                        card.set(DataComponents.CUSTOM_NAME, Component.literal(cfg.iffCode()));
                    }
                    yield card;
                }
            };
        }
    }

    public static final int SLOT_AIRFRAME = 0;
    public static final int SLOT_WARHEAD_START = 1;
    public static final int SLOT_WARHEAD_COUNT = 6;
    public static final int SLOT_MOD_START = 7;
    public static final int MAX_MODULE_BAYS = 5;
    public static final int BENCH_SLOT_COUNT = SLOT_MOD_START + MAX_MODULE_BAYS;

    // Shared layout coordinates (synchronized with AssemblyBenchScreen 224x224 chassis)
    public static final int FRAME_X = 16;
    public static final int FRAME_Y = 37;
    public static final int WARHEAD_X = 56;
    public static final int WARHEAD_Y = 37;
    public static final int WARHEAD_STEP = 20;
    public static final int MOD_X = 16;
    public static final int MOD_Y = 92;
    public static final int MOD_STEP = 22;

    private final ContainerLevelAccess access;
    private final Player ownerPlayer;
    private final BenchContainer bench = new BenchContainer();
    private boolean syncing;

    public AssemblyBenchMenu(int containerId, Inventory playerInventory, BlockPos pos) {
        super(ModernWarfareRegistries.ASSEMBLY_BENCH_MENU, containerId);
        this.access = ContainerLevelAccess.create(playerInventory.player.level(), pos);
        this.ownerPlayer = playerInventory.player;

        // Slot 0: Airframe / UAV bay
        addSlot(new Slot(bench, SLOT_AIRFRAME, FRAME_X, FRAME_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return MunitionConfig.airframeOf(stack) != null;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });

        // Slots 1..6: Dynamic Payload / MIRV RV rack (2 rows x 3 cols; inactive slots hidden completely)
        for (int i = 0; i < SLOT_WARHEAD_COUNT; i++) {
            final int rvIdx = i;
            int col = i % 3;
            int row = i / 3;
            addSlot(new Slot(bench, SLOT_WARHEAD_START + i, WARHEAD_X + col * WARHEAD_STEP, WARHEAD_Y + row * WARHEAD_STEP) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    WarheadKind.AirframeKind airframe = currentAirframe();
                    if (airframe == null || rvIdx >= MunitionConfig.maxWarheadSlots(airframe)) {
                        return false;
                    }
                    WarheadKind wk = WarheadKind.fromStack(stack);
                    return wk != null && wk.fits(airframe);
                }

                @Override
                public boolean isActive() {
                    WarheadKind.AirframeKind airframe = currentAirframe();
                    return airframe != null && rvIdx < MunitionConfig.maxWarheadSlots(airframe);
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
        }

        // Slots 7..11: Dynamic flowing module bays (bound left-to-right to activeBays(); zero dead gaps)
        for (int i = 0; i < MAX_MODULE_BAYS; i++) {
            final int bayIdx = i;
            addSlot(new Slot(bench, SLOT_MOD_START + i, MOD_X + i * MOD_STEP, MOD_Y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    ModuleBay bay = bayAt(bayIdx);
                    return bay != null && bay.accepts(stack);
                }

                @Override
                public boolean isActive() {
                    return bayAt(bayIdx) != null;
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
        }

        // Player inventory (3x9 + hotbar), centered in 224px bench width
        int invLeft = 31;
        int invTop = 139;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, invLeft + col * 18, invTop + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, invLeft + col * 18, invTop + 58));
        }
    }

    /** Returns the ordered, gap-free list of module bays supported by the given airframe. */
    public static List<ModuleBay> baysFor(@Nullable WarheadKind.AirframeKind airframe) {
        if (airframe == null) {
            return List.of();
        }
        return switch (airframe) {
            case BOMB -> List.of();
            case CRUISE -> List.of(ModuleBay.ECCM, ModuleBay.STEALTH, ModuleBay.CHAFF, ModuleBay.IFF);
            case BALLISTIC, MIRV -> List.of(ModuleBay.MARV, ModuleBay.IFF);
            case OWA -> List.of(ModuleBay.ECCM, ModuleBay.STEALTH, ModuleBay.COMMS, ModuleBay.IFF);
            case FPV_DRONE -> List.of(ModuleBay.ECCM, ModuleBay.COMMS, ModuleBay.THERMAL, ModuleBay.IFF);
        };
    }

    public List<ModuleBay> activeBays() {
        return baysFor(currentAirframe());
    }

    @Nullable
    public ModuleBay bayAt(int bayIdx) {
        List<ModuleBay> bays = activeBays();
        return bayIdx >= 0 && bayIdx < bays.size() ? bays.get(bayIdx) : null;
    }

    public int slotIndexForBay(ModuleBay bay) {
        int idx = activeBays().indexOf(bay);
        return idx >= 0 ? SLOT_MOD_START + idx : -1;
    }

    public ItemStack airframeStack() {
        return bench.getItem(SLOT_AIRFRAME);
    }

    @Nullable
    public WarheadKind.AirframeKind currentAirframe() {
        return MunitionConfig.airframeOf(bench.getItem(SLOT_AIRFRAME));
    }

    /** Programmatic helper for GameTests and server operations: inserts an airframe into Slot 0. */
    public void setAirframeForTest(ItemStack stack) {
        bench.setItem(SLOT_AIRFRAME, stack);
    }

    /** Programmatic helper for GameTests: inserts a warhead into a warhead slot index. */
    public void setSubSlotForTest(int slotIndex, ItemStack stack) {
        if (slotIndex >= SLOT_WARHEAD_START && slotIndex < BENCH_SLOT_COUNT) {
            bench.setItem(slotIndex, stack);
        }
    }

    /** Programmatic helper for GameTests: inserts a module into the dynamically bound bay slot. */
    public void setBayForTest(ModuleBay bay, ItemStack stack) {
        int slotIdx = slotIndexForBay(bay);
        if (slotIdx >= SLOT_MOD_START) {
            bench.setItem(slotIdx, stack);
        }
    }

    private void onAirframeSlotChanged() {
        if (syncing) {
            return;
        }
        syncing = true;
        try {
            for (int i = SLOT_WARHEAD_START; i < BENCH_SLOT_COUNT; i++) {
                bench.setItemRaw(i, ItemStack.EMPTY);
            }
            ItemStack airframe = bench.getItem(SLOT_AIRFRAME);
            WarheadKind.AirframeKind kind = MunitionConfig.airframeOf(airframe);
            if (kind != null) {
                MunitionConfig cfg = MunitionConfig.of(airframe);
                int maxW = MunitionConfig.maxWarheadSlots(kind);
                for (int i = 0; i < Math.min(maxW, cfg.warheads().size()); i++) {
                    bench.setItemRaw(SLOT_WARHEAD_START + i, new ItemStack(cfg.warheads().get(i).item()));
                }
                List<ModuleBay> bays = baysFor(kind);
                for (int i = 0; i < Math.min(MAX_MODULE_BAYS, bays.size()); i++) {
                    ItemStack unpacked = bays.get(i).unpack(cfg);
                    if (!unpacked.isEmpty()) {
                        bench.setItemRaw(SLOT_MOD_START + i, unpacked);
                    }
                }
            }
        } finally {
            syncing = false;
        }
        broadcastChanges();
    }

    private void onSubSlotChanged() {
        if (syncing) {
            return;
        }
        ItemStack airframe = bench.getItem(SLOT_AIRFRAME);
        WarheadKind.AirframeKind kind = MunitionConfig.airframeOf(airframe);
        if (kind == null) {
            return;
        }
        syncing = true;
        try {
            List<WarheadKind> warheads = new ArrayList<>();
            int maxW = MunitionConfig.maxWarheadSlots(kind);
            for (int i = 0; i < maxW; i++) {
                WarheadKind wk = WarheadKind.fromStack(bench.getItem(SLOT_WARHEAD_START + i));
                if (wk != null && wk.fits(kind)) {
                    warheads.add(wk);
                }
            }

            boolean eccm = false;
            boolean stealth = false;
            boolean chaff = false;
            boolean marv = false;
            boolean thermal = false;
            CommsLinkKind comms = CommsLinkKind.SHORT;
            String iffCode = "";

            List<ModuleBay> bays = baysFor(kind);
            for (int i = 0; i < Math.min(MAX_MODULE_BAYS, bays.size()); i++) {
                ItemStack s = bench.getItem(SLOT_MOD_START + i);
                if (s.isEmpty()) {
                    continue;
                }
                switch (bays.get(i)) {
                    case ECCM -> eccm = MunitionModuleKind.fromStack(s) == MunitionModuleKind.ECCM;
                    case STEALTH -> stealth = MunitionModuleKind.fromStack(s) == MunitionModuleKind.STEALTH;
                    case CHAFF -> chaff = MunitionModuleKind.fromStack(s) == MunitionModuleKind.CHAFF;
                    case MARV -> marv = MunitionModuleKind.fromStack(s) == MunitionModuleKind.MARV;
                    case COMMS -> {
                        CommsLinkKind parsed = CommsLinkKind.fromModuleStack(s);
                        if (parsed != null) {
                            comms = parsed;
                        }
                    }
                    case THERMAL -> thermal = MunitionModuleKind.fromStack(s) == MunitionModuleKind.THERMAL;
                    case IFF -> {
                        if (s.getItem() instanceof TransponderItem) {
                            String explicit = TransponderItem.codeOf(s);
                            if (!explicit.isEmpty()) {
                                iffCode = explicit;
                            } else {
                                String teamId = com.conasg.modernwarfare.mc.team.TeamManager.teamIdOf(ownerPlayer);
                                iffCode = teamId.isEmpty() ? TransponderItem.TEAM_IFF_MARKER : teamId;
                            }
                        }
                    }
                }
            }

            MunitionConfig.write(airframe, new MunitionConfig(warheads, eccm, stealth, chaff, marv, comms, iffCode, thermal));
        } finally {
            syncing = false;
        }
        broadcastChanges();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();

        if (index < BENCH_SLOT_COUNT) {
            if (!moveItemStackTo(stack, BENCH_SLOT_COUNT, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
            slot.setChanged();
        } else {
            if (MunitionConfig.airframeOf(stack) != null) {
                if (!bench.getItem(SLOT_AIRFRAME).isEmpty()) {
                    return ItemStack.EMPTY;
                }
                bench.setItem(SLOT_AIRFRAME, stack.split(1));
                slot.setChanged();
            } else {
                WarheadKind.AirframeKind airframe = currentAirframe();
                if (airframe == null) {
                    return ItemStack.EMPTY;
                }
                boolean placed = false;
                WarheadKind wk = WarheadKind.fromStack(stack);
                if (wk != null && wk.fits(airframe)) {
                    int maxW = MunitionConfig.maxWarheadSlots(airframe);
                    for (int i = 0; i < maxW; i++) {
                        if (bench.getItem(SLOT_WARHEAD_START + i).isEmpty()) {
                            bench.setItem(SLOT_WARHEAD_START + i, stack.split(1));
                            placed = true;
                            break;
                        }
                    }
                } else {
                    List<ModuleBay> bays = baysFor(airframe);
                    for (int i = 0; i < Math.min(MAX_MODULE_BAYS, bays.size()); i++) {
                        if (bays.get(i).accepts(stack) && bench.getItem(SLOT_MOD_START + i).isEmpty()) {
                            bench.setItem(SLOT_MOD_START + i, stack.split(1));
                            placed = true;
                            break;
                        }
                    }
                }
                if (!placed) {
                    return ItemStack.EMPTY;
                }
                slot.setChanged();
            }
        }
        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        ItemStack airframe = bench.getItem(SLOT_AIRFRAME);
        if (!airframe.isEmpty()) {
            syncing = true;
            try {
                bench.setItemRaw(SLOT_AIRFRAME, ItemStack.EMPTY);
                for (int i = SLOT_WARHEAD_START; i < BENCH_SLOT_COUNT; i++) {
                    bench.setItemRaw(i, ItemStack.EMPTY);
                }
            } finally {
                syncing = false;
            }
            clearContainer(player, new SimpleContainer(airframe));
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return access.evaluate((level, pos) ->
                level.getBlockState(pos).getBlock() instanceof AssemblyBenchBlock
                        && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0,
                true);
    }

    private final class BenchContainer extends SimpleContainer {
        BenchContainer() {
            super(BENCH_SLOT_COUNT);
        }

        void setItemRaw(int slot, ItemStack stack) {
            super.setItem(slot, stack);
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            super.setItem(slot, stack);
            if (!syncing) {
                if (slot == SLOT_AIRFRAME) {
                    onAirframeSlotChanged();
                } else {
                    onSubSlotChanged();
                }
            }
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            ItemStack out = super.removeItem(slot, amount);
            if (!syncing && !out.isEmpty()) {
                if (slot == SLOT_AIRFRAME) {
                    onAirframeSlotChanged();
                } else {
                    onSubSlotChanged();
                }
            }
            return out;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            ItemStack out = super.removeItemNoUpdate(slot);
            if (!syncing && !out.isEmpty()) {
                if (slot == SLOT_AIRFRAME) {
                    onAirframeSlotChanged();
                } else {
                    onSubSlotChanged();
                }
            }
            return out;
        }
    }
}
