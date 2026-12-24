package com.enderdev.automine;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/** Holds the movement and attack keys for you. Singleplayer only. */
final class AutoMiner {
    private static final float MAX_YAW_STEP = 9.0F;   // degrees per tick
    private static final float MAX_PITCH_STEP = 6.0F;
    private static final int STUCK_TICKS = 40;
    private static final int GIVE_UP_TICKS = 200;
    private static final int SKIP_TICKS = 600;

    private boolean active;
    private BlockPos target;
    private int targetTicks;
    private final Deque<BlockPos> path = new ArrayDeque<>();
    private final Map<BlockPos, Integer> skipped = new HashMap<>();
    private Vec3 lastPos = Vec3.ZERO;
    private int stuckTicks;
    private int searchCooldown;
    private int age;
    private float lastHealth;

    void toggle(Minecraft client) {
        if (active) {
            stop(client, "AutoMine off");
        } else if (client.player == null) {
            return;
        } else if (!client.hasSingleplayerServer()) {
            client.player.sendOverlayMessage(Component.literal("AutoMine only works in singleplayer"));
        } else {
            active = true;
            lastHealth = client.player.getHealth();
            skipped.clear();
            reset();
            client.player.sendOverlayMessage(Component.literal("AutoMine on"));
        }
    }

    private void stop(Minecraft client, String reason) {
        active = false;
        reset();
        releaseKeys(client);
        if (client.player != null) {
            client.player.sendOverlayMessage(Component.literal(reason));
        }
    }

    private void reset() {
        target = null;
        path.clear();
        stuckTicks = 0;
        searchCooldown = 0;
    }

    private static void releaseKeys(Minecraft client) {
        client.options.keyUp.setDown(false);
        client.options.keyJump.setDown(false);
        client.options.keyAttack.setDown(false);
    }

    void tick(Minecraft client) {
        if (!active) {
            return;
        }
        LocalPlayer player = client.player;
        if (player == null || client.level == null || !client.hasSingleplayerServer()) {
            stop(client, "AutoMine off");
            return;
        }
        releaseKeys(client);
        if (client.gui.screen() != null) {
            return; // paused while a menu or inventory is open
        }
        if (player.getHealth() < lastHealth) {
            stop(client, "AutoMine off: you took damage");
            return;
        }
        lastHealth = player.getHealth();
        ItemStack tool = player.getMainHandItem();
        if (tool.isDamageableItem() && tool.getMaxDamage() - tool.getDamageValue() <= 5) {
            stop(client, "AutoMine off: tool almost broken");
            return;
        }

        age++;
        skipped.values().removeIf(expiry -> expiry < age);
        Level level = client.level;

        BlockPos previous = target;
        if (target == null || !Navigator.canMine(level, player, player.getEyePosition(), target)) {
            target = Navigator.nearestTarget(level, player, player.blockPosition(),
                    player.getEyePosition(), skipped.keySet());
        }
        if (target != null) {
            if (!target.equals(previous)) {
                targetTicks = 0;
            }
            mine(client, level, player);
        } else {
            walk(client, level, player);
        }
    }

    private void mine(Minecraft client, Level level, LocalPlayer player) {
        path.clear();
        if (++targetTicks > GIVE_UP_TICKS) {
            skipped.put(target, age + SKIP_TICKS);
            target = null;
            return;
        }
        Vec3 aim = Navigator.aimPoint(level, player, player.getEyePosition(), target);
        if (aim == null) {
            return;
        }
        lookAt(player, aim);
        // Only attack once the crosshair is really on a permitted block.
        BlockPos looking = Navigator.blockInCrosshair(level, player);
        if (looking != null && Navigator.isSafeTarget(level, player, looking)) {
            client.options.keyAttack.setDown(true);
        }
    }

    private void walk(Minecraft client, Level level, LocalPlayer player) {
        if (path.isEmpty()) {
            if (searchCooldown-- > 0) {
                return;
            }
            path.addAll(Navigator.findPath(level, player, skipped.keySet()));
            stuckTicks = 0;
            if (path.isEmpty()) {
                searchCooldown = 40;
                player.sendOverlayMessage(Component.literal("AutoMine: nothing reachable nearby"));
                return;
            }
        }

        BlockPos next = path.peekFirst();
        double dx = next.getX() + 0.5 - player.getX();
        double dz = next.getZ() + 0.5 - player.getZ();
        if (dx * dx + dz * dz < 0.12 && Math.abs(next.getY() - player.getY()) < 1.0) {
            path.removeFirst();
            return;
        }

        float off = lookAt(player, new Vec3(next.getX() + 0.5, player.getEyeY() - 0.3, next.getZ() + 0.5));
        if (off < 30.0F) {
            client.options.keyUp.setDown(true);
            if (next.getY() > player.getY() + 0.5) {
                client.options.keyJump.setDown(true);
            }
        }

        if (player.position().distanceToSqr(lastPos) < 0.0025) {
            if (++stuckTicks > STUCK_TICKS) {
                skipped.put(path.peekLast(), age + SKIP_TICKS);
                path.clear();
                stuckTicks = 0;
            }
        } else {
            stuckTicks = 0;
        }
        lastPos = player.position();
    }

    /** Eases the view toward a point. Returns how far off the yaw was, in degrees. */
    private static float lookAt(LocalPlayer player, Vec3 point) {
        Vec3 d = point.subtract(player.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        float yawDiff = ((yaw - player.getYRot()) % 360.0F + 540.0F) % 360.0F - 180.0F;
        float pitchDiff = pitch - player.getXRot();
        player.setYRot(player.getYRot() + ease(yawDiff, MAX_YAW_STEP));
        player.setXRot(player.getXRot() + ease(pitchDiff, MAX_PITCH_STEP));
        return Math.abs(yawDiff);
    }

    /** Fast when far away, slowing down as it arrives. */
    private static float ease(float diff, float max) {
        return Math.max(-max, Math.min(max, diff * 0.35F));
    }
}
