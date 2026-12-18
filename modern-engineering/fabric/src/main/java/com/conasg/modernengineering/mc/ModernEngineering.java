package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.NetworkDevice;
import com.conasg.modernengineering.api.industrial.IndustrialRecipes;
import com.conasg.modernengineering.mc.gametest.ModernEngineeringGameTests;
import com.conasg.modernengineering.mc.industrial.EngineeringMaterials;
import com.conasg.modernengineering.mc.network.ModernEngineeringNetwork;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Main entrypoint for Modern Engineering on Fabric 26.3. */
public final class ModernEngineering implements ModInitializer {

    public static final String MOD_ID = "modern_engineering";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        ModernEngineeringRegistries.register();
        EngineeringMaterials.register();
        IndustrialRecipes.registerDefaults();
        ModernEngineeringNetwork.register();
        CableWorldManager.registerEvents();
        ModernEngineeringGameTests.register();
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            WirelessLinkRegistry.clearAll();
            PowerGridRouter.clearAll();
        });

        // Right-clicking any NetworkDevice block with a named Name Tag assigns a custom label on all monitors
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (!stack.is(Items.NAME_TAG) || !stack.has(DataComponents.CUSTOM_NAME)) {
                return InteractionResult.PASS;
            }
            if (!(world.getBlockEntity(hitResult.getBlockPos()) instanceof NetworkDevice)) {
                return InteractionResult.PASS;
            }
            if (!world.isClientSide() && world instanceof ServerLevel serverLevel) {
                String label = stack.getHoverName().getString().trim();
                EngineeringNetworkApi.setCustomLabel(serverLevel, hitResult.getBlockPos(), label);
                player.sendOverlayMessage(Component.literal("Labeled network device: " + label));
                world.playSound(null, hitResult.getBlockPos(),
                        SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.PLAYERS, 0.6f, 1.3f);
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
            }
            return InteractionResult.SUCCESS;
        });

        LOGGER.info("Modern Engineering initialized");
    }
}
