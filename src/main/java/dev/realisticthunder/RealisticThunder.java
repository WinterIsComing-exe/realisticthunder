package dev.realisticthunder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

@Mod("realisticthunder")
public class RealisticThunder {
    private static final double DOUBLE_STRIKE_CHANCE = 0.30;
    private static final int DOUBLE_MIN_DELAY = 3;
    private static final int DOUBLE_MAX_DELAY = 6;
    private static final double MEGA_CHANCE = 0.03;
    private static final int[] MEGA_DELAYS = {2, 4, 7, 9, 13, 16};
    private static final double MIN_DIST = 12.0;
    private static final double MAX_DIST = 140.0;
    private static final double SOUND_SPEED = 343.0;
    private static final int MAX_RUMBLE_DELAY_TICKS = 20 * 8;

    private static final class Pending {
        final ServerLevel level;
        final ServerPlayer player;
        final long dueTick;
        final float volume;
        final float pitch;
        final boolean impact;
        final boolean mega;

        Pending(ServerLevel level, ServerPlayer player, long dueTick, float volume, float pitch, boolean impact,
                boolean mega) {
            this.level = level;
            this.player = player;
            this.dueTick = dueTick;
            this.volume = volume;
            this.pitch = pitch;
            this.impact = impact;
            this.mega = mega;
        }
    }

    private static final class PendingBolt {
        final ServerLevel level;
        final BlockPos pos;
        final long dueTick;

        PendingBolt(ServerLevel level, BlockPos pos, long dueTick) {
            this.level = level;
            this.pos = pos;
            this.dueTick = dueTick;
        }
    }

    private final List<Pending> pending = new ArrayList<>();
    private final List<PendingBolt> pendingBolts = new ArrayList<>();
    private final Map<ServerLevel, Long> nextStrike = new HashMap<>();

    public RealisticThunder(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(this::onLevelTick);
    }

    private void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        processPending(level);
        processPendingBolts(level);

        if (!level.isThundering()) {
            nextStrike.remove(level);
            return;
        }
        RandomSource random = level.getRandom();
        long now = level.getGameTime();
        Long due = nextStrike.get(level);
        if (due == null) {
            nextStrike.put(level, now + nextGap(random));
            return;
        }
        if (now < due) {
            return;
        }
        nextStrike.put(level, now + nextGap(random));
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) {
            return;
        }
        ServerPlayer target = players.get(random.nextInt(players.size()));

        boolean mega = random.nextDouble() < MEGA_CHANCE;
        double r = random.nextDouble();
        double dist = mega ? 30.0 + random.nextDouble() * 40.0 : MIN_DIST + (MAX_DIST - MIN_DIST) * r * r;
        double angle = random.nextDouble() * Math.PI * 2.0;
        int x = (int) Math.floor(target.getX() + Math.cos(angle) * dist);
        int z = (int) Math.floor(target.getZ() + Math.sin(angle) * dist);

        BlockPos column = new BlockPos(x, 0, z);
        if (!level.isLoaded(column)) {
            return;
        }
        BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);

        BlockPos hit = spawnBolt(level, ground);
        if (hit == null) {
            return;
        }
        queueRumble(level, random, hit, mega);

        if (mega) {
            for (int d : MEGA_DELAYS) {
                BlockPos near = new BlockPos(
                        hit.getX() + random.nextInt(7) - 3, 0, hit.getZ() + random.nextInt(7) - 3);
                pendingBolts.add(new PendingBolt(level, near, now + d + random.nextInt(2)));
            }
        } else if (random.nextDouble() < DOUBLE_STRIKE_CHANCE) {
            int delay = DOUBLE_MIN_DELAY + random.nextInt(DOUBLE_MAX_DELAY - DOUBLE_MIN_DELAY + 1);
            BlockPos nearby = new BlockPos(
                    ground.getX() + random.nextInt(9) - 4, 0, ground.getZ() + random.nextInt(9) - 4);
            pendingBolts.add(new PendingBolt(level, nearby, now + delay));
        }
    }

    private static int nextGap(RandomSource random) {
        double roll = random.nextDouble();
        if (roll < 0.15) {
            return 160 + random.nextInt(141);
        }
        if (roll < 0.30) {
            return 15 + random.nextInt(36);
        }
        return 40 + random.nextInt(101);
    }

    private static BlockPos spawnBolt(ServerLevel level, BlockPos column) {
        if (!level.isLoaded(column)) {
            return null;
        }
        BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) {
            return null;
        }
        bolt.moveTo(Vec3.atBottomCenterOf(ground));
        level.addFreshEntity(bolt);
        return ground;
    }

    private void processPendingBolts(ServerLevel level) {
        if (pendingBolts.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        pendingBolts.removeIf(b -> {
            if (b.level != level || now < b.dueTick) {
                return false;
            }
            spawnBolt(level, b.pos);
            return true;
        });
    }

    private void queueRumble(ServerLevel level, RandomSource random, BlockPos strike, boolean mega) {
        long now = level.getGameTime();
        for (ServerPlayer player : level.players()) {
            double d = Math.sqrt(player.distanceToSqr(strike.getX() + 0.5, strike.getY(), strike.getZ() + 0.5));
            if (d > (mega ? 400.0 : 300.0)) {
                continue;
            }
            int delay = (int) Math.min(MAX_RUMBLE_DELAY_TICKS, d / SOUND_SPEED * 20.0);
            float volume = (float) Math.max(0.35, 1.6 - d / 120.0);
            float pitch = (float) (0.45 + random.nextFloat() * 0.2 + Math.min(0.15, 0.15 * (1.0 - d / 200.0)));
            boolean impact = mega || d < 40.0;
            if (mega) {
                volume = 1.0f;
                pitch = 0.3f + random.nextFloat() * 0.1f;
            }
            pending.add(new Pending(level, player, now + Math.max(1, delay), volume, Math.max(0.3f, pitch), impact, mega));
        }
    }

    private void processPending(ServerLevel level) {
        if (pending.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        pending.removeIf(p -> {
            if (p.level != level) {
                return false;
            }
            if (now < p.dueTick) {
                return false;
            }
            if (p.player.isRemoved() || p.player.serverLevel() != level) {
                return true;
            }
            p.player.playNotifySound(SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, p.volume, p.pitch);
            if (p.mega) {
                p.player.playNotifySound(SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 1.0f, p.pitch * 0.75f);
                p.player.playNotifySound(SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 1.0f, p.pitch * 1.3f);
                p.player.playNotifySound(SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.WEATHER, 1.0f, 0.5f);
                p.player.playNotifySound(SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.WEATHER, 1.0f, 0.35f);
            } else if (p.impact) {
                p.player.playNotifySound(SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.WEATHER, 1.0f, 0.6f);
            }
            return true;
        });
    }
}
