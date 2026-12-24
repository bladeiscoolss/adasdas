package com.enderdev.automine;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

public final class AutoMineClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        KeyMapping toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.automine.toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_J,
                KeyMapping.Category.MISC));

        AutoMiner miner = new AutoMiner();

        // Start of tick, so the keys we hold are read by the game in this same tick.
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            while (toggle.consumeClick()) {
                miner.toggle(client);
            }
            miner.tick(client);
        });
    }
}
