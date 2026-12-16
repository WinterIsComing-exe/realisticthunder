package dev.realisticthunder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.SkeletonHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityStruckByLightningEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

@Mod("realisticthunder")
public class RealisticThunder {

    public static class Config {
        public static final ModConfigSpec SPEC;
        public static final ModConfigSpec.DoubleValue GAP_SCALE;
        public static final ModConfigSpec.DoubleValue DOUBLE_CHANCE;
        public static final ModConfigSpec.DoubleValue TRIPLE_CHANCE;
        public static final ModConfigSpec.DoubleValue MEGA_CHANCE;
        public static final ModConfigSpec.DoubleValue SURGE_CHANCE;
        public static final ModConfigSpec.DoubleValue OPEN_FIELD_CHANCE;
        public static final ModConfigSpec.DoubleValue ARMOR_ATTRACT;
        public static final ModConfigSpec.DoubleValue HORROR_CHANCE;
        public static final ModConfigSpec.IntValue HUNGER_DRAIN;
        public static final ModConfigSpec.DoubleValue BLIND_SECONDS;
        public static final ModConfigSpec.DoubleValue FIRE_KEEP_CHANCE;
        public static final ModConfigSpec.DoubleValue BURN_CHANCE;
        public static final ModConfigSpec.DoubleValue TRAP_SCALE;
        public static final ModConfigSpec.IntValue ROD_RADIUS;
        public static final ModConfigSpec.DoubleValue LIGHTNING_HEARTS;
        public static final ModConfigSpec.BooleanValue MERCY;
        public static final ModConfigSpec.DoubleValue CREATURE_TARGET_CHANCE;
        public static final ModConfigSpec.DoubleValue ANIMAL_TARGET_CHANCE;
        public static final ModConfigSpec.DoubleValue ANIMAL_SHIELD;
        public static final ModConfigSpec.BooleanValue PROTECT_PETS;
        public static final ModConfigSpec.BooleanValue WARNING;
        public static final ModConfigSpec.BooleanValue PROTECT_ITEMS;

        static {
            ModConfigSpec.Builder b = new ModConfigSpec.Builder();
            GAP_SCALE = b.comment("Multiplies the time between strikes. 1.0 = about 5 s on average. Higher = rarer.")
                    .defineInRange("gapScale", 1.0, 0.1, 10.0);
            DOUBLE_CHANCE = b.comment("Chance a strike gets a quick second stroke (about 0.1 s later).")
                    .defineInRange("doubleStrikeChance", 0.35, 0.0, 1.0);
            TRIPLE_CHANCE = b.comment("Chance that a double stroke also gets a third stroke.")
                    .defineInRange("tripleStrikeChance", 0.25, 0.0, 1.0);
            MEGA_CHANCE = b.comment("Chance of a rare mega strike (rapid white flashes, huge layered thunder).")
                    .defineInRange("megaStrikeChance", 0.03, 0.0, 1.0);
            SURGE_CHANCE = b.comment("Chance per strike to start a surge: a very fast, wide barrage of strikes for a few seconds.")
                    .defineInRange("surgeChance", 0.05, 0.0, 1.0);
            OPEN_FIELD_CHANCE = b.comment("Chance a strike aimed at an exposed player (open field, nothing taller nearby) hits them directly.")
                    .defineInRange("openFieldHitChance", 0.20, 0.0, 1.0);
            ARMOR_ATTRACT = b.comment("Extra direct-hit chance for each armor piece an exposed player wears.")
                    .defineInRange("armorAttractBonus", 0.02, 0.0, 0.2);
            HORROR_CHANCE = b.comment("Chance a strike ignores all shelter and hits a player directly, even indoors. 0 = never.")
                    .defineInRange("horrorStrikeChance", 0.012, 0.0, 1.0);
            HUNGER_DRAIN = b.comment("Hunger points lost by a player struck by lightning (2 points = 1 shank, so 6 = 3 shanks). 0 = off.")
                    .defineInRange("hungerDrain", 6, 0, 20);
            BLIND_SECONDS = b.comment("Seconds of flash blindness for a player directly struck. 0 = off.")
                    .defineInRange("strikeBlindSeconds", 0.4, 0.0, 10.0);
            FIRE_KEEP_CHANCE = b.comment("Chance a bolt is allowed to leave fire behind. Fire is never kept near wood, hay, wool or Farmer's Delight blocks.")
                    .defineInRange("fireKeepChance", 0.06, 0.0, 1.0);
            BURN_CHANCE = b.comment("Chance a struck creature keeps burning. Otherwise the burning is put out.")
                    .defineInRange("burnChance", 0.10, 0.0, 1.0);
            TRAP_SCALE = b.comment("Scales the vanilla skeleton horse trap chance. 1.0 = vanilla per strike, 0 = off.")
                    .defineInRange("skeletonTrapScale", 0.25, 0.0, 5.0);
            ROD_RADIUS = b.comment("Lightning rods within this many blocks of a strike attract it (vanilla is 128).")
                    .defineInRange("lightningRodRadius", 128, 0, 512);
            LIGHTNING_HEARTS = b.comment("Damage a lightning hit does to a player, in hearts (before armor).")
                    .defineInRange("lightningDamageHearts", 4.0, 0.5, 20.0);
            MERCY = b.comment("If true, a hit can never take a player below half a heart. Only a hit at half a heart kills.")
                    .define("mercyRule", true);
            CREATURE_TARGET_CHANCE = b.comment("Chance a strike aims at an exposed non-animal creature near the target spot instead of the ground.")
                    .defineInRange("creatureTargetChance", 0.04, 0.0, 1.0);
            ANIMAL_TARGET_CHANCE = b.comment("Same, but for animals (cows, chickens, modded animals). Keep this very low to protect farms.")
                    .defineInRange("animalTargetChance", 0.005, 0.0, 1.0);
            ANIMAL_SHIELD = b.comment("Chance that an animal or villager caught in a bolt is shielded from it (no damage, no transformation).")
                    .defineInRange("animalShield", 0.85, 0.0, 1.0);
            PROTECT_PETS = b.comment("Tamed pets are never struck.")
                    .define("protectTamedPets", true);
            WARNING = b.comment("Play faint, low rumbles when a thunderstorm begins and fades out when it ends.")
                    .define("warningRumble", true);
            PROTECT_ITEMS = b.comment("Lightning never destroys dropped items (Corpse mod entities are always protected).")
                    .define("protectItems", true);
            SPEC = b.build();
        }
    }

    private enum Kind {
        NORMAL, MEGA, HORROR
    }

    private record Task(ServerLevel level, long due, Runnable run) {
    }

    private static final class Surge {
        long end;
        long next;
    }

    private static final int[] MEGA_DELAYS = {1, 2, 4, 5, 7, 9, 10, 12};
    private static final double MIN_DIST = 12.0;
    private static final double MAX_DIST = 140.0;
    private static final double SOUND_SPEED = 343.0;
    private static final int MAX_RUMBLE_DELAY_TICKS = 20 * 8;

    private final List<Task> tasks = new ArrayList<>();
    private final Map<ServerLevel, Long> nextStrike = new HashMap<>();
    private final Map<ServerLevel, Surge> surges = new HashMap<>();

    public RealisticThunder(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        NeoForge.EVENT_BUS.addListener(this::onLevelTick);
        NeoForge.EVENT_BUS.addListener(this::onStruck);
        NeoForge.EVENT_BUS.addListener(this::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(this::onServerStopped);
        NeoForge.EVENT_BUS.addListener(this::onCommands);
    }

    private void onServerStopped(ServerStoppedEvent event) {
        tasks.clear();
        nextStrike.clear();
        surges.clear();
    }

    private void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("realisticthunder")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("strike").executes(ctx -> runTest(ctx.getSource(), "strike")))
                .then(Commands.literal("mega").executes(ctx -> runTest(ctx.getSource(), "mega")))
                .then(Commands.literal("horror").executes(ctx -> runTest(ctx.getSource(), "horror")))
                .then(Commands.literal("surge").executes(ctx -> runTest(ctx.getSource(), "surge"))));
    }

    private int runTest(CommandSourceStack source, String what) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("Run this command as a player."));
            return 0;
        }
        ServerLevel level = player.serverLevel();
        RandomSource random = level.getRandom();
        long now = level.getGameTime();
        switch (what) {
            case "mega" -> megaStrike(level, random, player);
            case "horror" -> {
                BlockPos at = player.blockPosition();
                strikeBolt(level, random, at, Kind.HORROR, true, true);
                scheduleFollowUps(level, random, at);
            }
            case "surge" -> {
                if (!level.isThundering()) {
                    level.setWeatherParameters(0, 6000, true, true);
                }
                startSurge(level, random, now);
            }
            default -> {
                double r = random.nextDouble();
                strikeAround(level, random, player, MIN_DIST + (MAX_DIST - MIN_DIST) * r * r, Kind.NORMAL, true);
            }
        }
        source.sendSuccess(() -> Component.literal("Realistic Thunder: " + what), false);
        return 1;
    }

    private void schedule(ServerLevel level, int delayTicks, Runnable run) {
        tasks.add(new Task(level, level.getGameTime() + Math.max(1, delayTicks), run));
    }

    private void runDueTasks(ServerLevel level) {
        if (tasks.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        List<Task> due = null;
        for (Iterator<Task> it = tasks.iterator(); it.hasNext();) {
            Task t = it.next();
            if (t.level() == level && now >= t.due()) {
                if (due == null) {
                    due = new ArrayList<>();
                }
                due.add(t);
                it.remove();
            }
        }
        if (due != null) {
            for (Task t : due) {
                t.run().run();
            }
        }
    }

    private void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        runDueTasks(level);

        if (!level.isThundering()) {
            Long was = nextStrike.remove(level);
            surges.remove(level);
            if (was != null && Config.WARNING.get()) {
                startFadeOut(level, level.getRandom());
            }
            return;
        }
        RandomSource random = level.getRandom();
        long now = level.getGameTime();

        Surge surge = surges.get(level);
        if (surge != null) {
            if (now >= surge.end) {
                surges.remove(level);
            } else if (now >= surge.next) {
                surge.next = now + 2 + random.nextInt(7);
                ServerPlayer p = randomPlayer(level, random);
                if (p != null) {
                    strikeAround(level, random, p, 15.0 + random.nextDouble() * 155.0, Kind.NORMAL, false);
                }
            }
        }

        Long due = nextStrike.get(level);
        if (due == null) {
            // The storm just started: warn first, then begin striking.
            if (Config.WARNING.get()) {
                startWarning(level, random);
                nextStrike.put(level, now + 240 + random.nextInt(160));
            } else {
                nextStrike.put(level, now + nextGap(random));
            }
            return;
        }
        if (now < due) {
            return;
        }
        nextStrike.put(level, now + nextGap(random));
        ServerPlayer target = randomPlayer(level, random);
        if (target == null) {
            return;
        }
        normalStrike(level, random, target, now);
    }

    private void startWarning(ServerLevel level, RandomSource random) {
        int[] delays = {10, 90 + random.nextInt(40), 170 + random.nextInt(60)};
        float[] vols = {0.35f, 0.5f, 0.7f};
        for (int i = 0; i < delays.length; i++) {
            float vol = vols[i];
            float pitch = 0.35f + random.nextFloat() * 0.1f;
            schedule(level, delays[i], () -> {
                for (ServerPlayer p : level.players()) {
                    play(p, SoundEvents.LIGHTNING_BOLT_THUNDER, vol, pitch);
                }
            });
        }
    }

    private void startFadeOut(ServerLevel level, RandomSource random) {
        int[] delays = {20, 110 + random.nextInt(50)};
        float[] vols = {0.45f, 0.3f};
        for (int i = 0; i < delays.length; i++) {
            float vol = vols[i];
            float pitch = 0.35f + random.nextFloat() * 0.1f;
            schedule(level, delays[i], () -> {
                for (ServerPlayer p : level.players()) {
                    play(p, SoundEvents.LIGHTNING_BOLT_THUNDER, vol, pitch);
                }
            });
        }
    }

    private static ServerPlayer randomPlayer(ServerLevel level, RandomSource random) {
        List<ServerPlayer> all = level.players();
        if (all.isEmpty()) {
            return null;
        }
        return all.get(random.nextInt(all.size()));
    }

    private static int nextGap(RandomSource random) {
        double roll = random.nextDouble();
        int base;
        if (roll < 0.15) {
            base = 160 + random.nextInt(141);
        } else if (roll < 0.30) {
            base = 15 + random.nextInt(36);
        } else {
            base = 40 + random.nextInt(101);
        }
        return (int) Math.max(1, base * Config.GAP_SCALE.get());
    }

    private void startSurge(ServerLevel level, RandomSource random, long now) {
        Surge s = new Surge();
        s.end = now + 60 + random.nextInt(121);
        s.next = now + 1;
        surges.put(level, s);
    }

    private void megaStrike(ServerLevel level, RandomSource random, ServerPlayer target) {
        BlockPos hit = strikeAround(level, random, target, 30.0 + random.nextDouble() * 40.0, Kind.MEGA, true);
        if (hit == null) {
            return;
        }
        for (int d : MEGA_DELAYS) {
            BlockPos near = jitter(hit, 3, random);
            int delay = d + random.nextInt(2);
            schedule(level, delay, () -> strikeBolt(level, random, near, Kind.NORMAL, false, false));
        }
    }

    private void normalStrike(ServerLevel level, RandomSource random, ServerPlayer target, long now) {
        if (!surges.containsKey(level) && random.nextDouble() < Config.SURGE_CHANCE.get()) {
            startSurge(level, random, now);
        }

        if (!target.isSpectator()) {
            if (random.nextDouble() < Config.HORROR_CHANCE.get()) {
                BlockPos at = target.blockPosition();
                strikeBolt(level, random, at, Kind.HORROR, true, true);
                scheduleFollowUps(level, random, at);
                return;
            }
            int armorPieces = 0;
            for (ItemStack armor : target.getArmorSlots()) {
                if (!armor.isEmpty()) {
                    armorPieces++;
                }
            }
            double hitChance = Config.OPEN_FIELD_CHANCE.get() + armorPieces * Config.ARMOR_ATTRACT.get();
            if (random.nextDouble() < hitChance && isExposed(level, target)) {
                BlockPos at = target.blockPosition();
                strikeBolt(level, random, at, Kind.NORMAL, true, true);
                scheduleFollowUps(level, random, at);
                return;
            }
        }

        if (random.nextDouble() < Config.MEGA_CHANCE.get()) {
            megaStrike(level, random, target);
            return;
        }
        double r = random.nextDouble();
        double dist = MIN_DIST + (MAX_DIST - MIN_DIST) * r * r;
        BlockPos hit = strikeAround(level, random, target, dist, Kind.NORMAL, true);
        if (hit == null) {
            return;
        }
        scheduleFollowUps(level, random, hit);
    }

    private void scheduleFollowUps(ServerLevel level, RandomSource random, BlockPos hit) {
        if (random.nextDouble() >= Config.DOUBLE_CHANCE.get()) {
            return;
        }
        int d1 = 1 + random.nextInt(3);
        BlockPos second = jitter(hit, 3, random);
        schedule(level, d1, () -> strikeBolt(level, random, second, Kind.NORMAL, false, false));
        if (random.nextDouble() < Config.TRIPLE_CHANCE.get()) {
            int d2 = d1 + 1 + random.nextInt(3);
            BlockPos third = jitter(hit, 3, random);
            schedule(level, d2, () -> strikeBolt(level, random, third, Kind.NORMAL, false, false));
        }
    }

    private static BlockPos jitter(BlockPos pos, int radius, RandomSource random) {
        return new BlockPos(
                pos.getX() + random.nextInt(radius * 2 + 1) - radius,
                pos.getY(),
                pos.getZ() + random.nextInt(radius * 2 + 1) - radius);
    }

    private BlockPos strikeAround(ServerLevel level, RandomSource random, ServerPlayer center, double dist, Kind kind,
            boolean withSound) {
        double angle = random.nextDouble() * Math.PI * 2.0;
        int x = (int) Math.floor(center.getX() + Math.cos(angle) * dist);
        int z = (int) Math.floor(center.getZ() + Math.sin(angle) * dist);
        BlockPos column = new BlockPos(x, 0, z);
        return strikeBolt(level, random, column, kind, false, withSound);
    }

    /** Players in open ground with nothing taller nearby are the tallest thing around. */
    private static boolean isExposed(ServerLevel level, ServerPlayer player) {
        BlockPos pos = player.blockPosition();
        if (!level.canSeeSky(pos)) {
            return false;
        }
        int py = pos.getY();
        for (int ring = 1; ring <= 3; ring++) {
            double radius = ring * 4.0;
            for (int i = 0; i < 12; i++) {
                double a = i * (Math.PI * 2.0 / 12.0);
                int x = (int) Math.floor(pos.getX() + Math.cos(a) * radius);
                int z = (int) Math.floor(pos.getZ() + Math.sin(a) * radius);
                if (!level.isLoaded(new BlockPos(x, py, z))) {
                    continue;
                }
                if (level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) > py + 3) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Like vanilla: lightning rod in range first, rarely an exposed creature, else the surface. */
    private BlockPos findTarget(ServerLevel level, RandomSource random, BlockPos column) {
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
        Optional<BlockPos> rod = level.getPoiManager().findClosest(
                holder -> holder.is(PoiTypes.LIGHTNING_ROD),
                p -> p.getY() == level.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ()) - 1,
                top,
                Config.ROD_RADIUS.get(),
                PoiManager.Occupancy.ANY);
        if (rod.isPresent()) {
            return rod.get().above();
        }
        AABB box = AABB.encapsulatingFullBlocks(top, new BlockPos(top.getX(), level.getMaxBuildHeight(), top.getZ()))
                .inflate(3.0);
        List<LivingEntity> list = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != null && e.isAlive() && level.canSeeSky(e.blockPosition()));
        if (!list.isEmpty()) {
            LivingEntity chosen = list.get(random.nextInt(list.size()));
            double chance = chosen instanceof Animal ? Config.ANIMAL_TARGET_CHANCE.get()
                    : Config.CREATURE_TARGET_CHANCE.get();
            if (random.nextDouble() < chance) {
                return chosen.blockPosition();
            }
        }
        if (top.getY() == level.getMinBuildHeight() - 1) {
            top = top.above(2);
        }
        return top;
    }

    private BlockPos strikeBolt(ServerLevel level, RandomSource random, BlockPos pos, Kind kind, boolean exact,
            boolean withSound) {
        BlockPos at;
        if (exact) {
            at = pos;
        } else {
            if (!level.isLoaded(pos)) {
                return null;
            }
            at = findTarget(level, random, pos);
        }
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) {
            return null;
        }
        bolt.moveTo(Vec3.atBottomCenterOf(at));

        boolean trap = false;
        if (!exact && withSound && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) {
            DifficultyInstance diff = level.getCurrentDifficultyAt(at);
            if (random.nextDouble() < diff.getEffectiveDifficulty() * 0.01 * Config.TRAP_SCALE.get()
                    && !level.getBlockState(at.below()).is(Blocks.LIGHTNING_ROD)) {
                SkeletonHorse horse = EntityType.SKELETON_HORSE.create(level);
                if (horse != null) {
                    horse.setTrap(true);
                    horse.setAge(0);
                    horse.setPos(at.getX(), at.getY(), at.getZ());
                    level.addFreshEntity(horse);
                    trap = true;
                }
            }
        }
        bolt.setVisualOnly(trap);
        level.addFreshEntity(bolt);

        if (!trap) {
            boolean keep = random.nextDouble() < Config.FIRE_KEEP_CHANCE.get();
            BlockPos fireAt = at;
            int[] times = {2, 12, 24, 36};
            for (int t : times) {
                schedule(level, t, () -> clearFire(level, fireAt, keep));
            }
        }
        if (withSound) {
            rumble(level, random, at, kind);
        }
        return at;
    }

    private static void clearFire(ServerLevel level, BlockPos center, boolean keepSome) {
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 3, 2))) {
            BlockState state = level.getBlockState(p);
            if (!state.is(BlockTags.FIRE)) {
                continue;
            }
            if (!keepSome || nearWood(level, p)) {
                level.removeBlock(p, false);
            }
        }
    }

    private static boolean nearWood(ServerLevel level, BlockPos center) {
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-4, -4, -4), center.offset(4, 4, 4))) {
            BlockState s = level.getBlockState(p);
            if (s.isAir()) {
                continue;
            }
            if (s.is(BlockTags.PLANKS) || s.is(BlockTags.LOGS) || s.is(BlockTags.WOODEN_STAIRS)
                    || s.is(BlockTags.WOODEN_SLABS) || s.is(BlockTags.WOODEN_FENCES)
                    || s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.WOODEN_TRAPDOORS)
                    || s.is(Blocks.HAY_BLOCK) || s.is(BlockTags.WOOL) || s.is(BlockTags.WOOL_CARPETS)) {
                return true;
            }
            if (BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace().equals("farmersdelight")) {
                return true;
            }
        }
        return false;
    }

    private void onStruck(EntityStruckByLightningEvent event) {
        Entity entity = event.getEntity();
        String namespace = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace();
        if (namespace.equals("corpse") || (Config.PROTECT_ITEMS.get() && entity instanceof ItemEntity)) {
            event.setCanceled(true);
            return;
        }
        if (!(entity.level() instanceof ServerLevel level)) {
            return;
        }
        RandomSource random = level.getRandom();
        if (entity instanceof TamableAnimal pet && pet.isTame() && Config.PROTECT_PETS.get()) {
            event.setCanceled(true);
            return;
        }
        if ((entity instanceof Animal || entity instanceof AbstractVillager)
                && random.nextDouble() < Config.ANIMAL_SHIELD.get()) {
            event.setCanceled(true);
            return;
        }
        if (entity instanceof ServerPlayer player && !player.isCreative() && !player.isSpectator()) {
            int drain = Config.HUNGER_DRAIN.get();
            if (drain > 0) {
                int food = player.getFoodData().getFoodLevel();
                player.getFoodData().setFoodLevel(Math.max(0, food - drain));
            }
            double blind = Config.BLIND_SECONDS.get();
            if (blind > 0.0) {
                player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, (int) (blind * 20.0), 0));
            }
        }
        if (entity instanceof LivingEntity && random.nextDouble() >= Config.BURN_CHANCE.get()) {
            schedule(level, 1, () -> entity.setRemainingFireTicks(0));
        }
    }

    /** Lightning does a fixed number of hearts to players, and cannot finish them off until half a heart is left. */
    private void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!event.getSource().is(DamageTypes.LIGHTNING_BOLT)) {
            return;
        }
        float amount = (float) (Config.LIGHTNING_HEARTS.get() * 2.0);
        if (Config.MERCY.get()) {
            float health = player.getHealth();
            if (health > 1.0f) {
                amount = Math.min(amount, health - 1.0f);
            }
        }
        event.setAmount(amount);
    }

    private void rumble(ServerLevel level, RandomSource random, BlockPos strike, Kind kind) {
        boolean big = kind != Kind.NORMAL;
        double range = big ? 400.0 : 300.0;
        for (ServerPlayer player : level.players()) {
            double d = Math.sqrt(player.distanceToSqr(strike.getX() + 0.5, strike.getY(), strike.getZ() + 0.5));
            if (d > range) {
                continue;
            }
            int delay = (int) Math.min(MAX_RUMBLE_DELAY_TICKS, d / SOUND_SPEED * 20.0);
            float farVolume = (float) Math.max(0.35, 1.6 - d / 120.0);
            float farPitch = 0.45f + random.nextFloat() * 0.2f;
            float volume = big ? 1.0f : farVolume;
            float pitch = big ? 0.3f + random.nextFloat() * 0.1f : farPitch;
            boolean close = d < 45.0;
            boolean horror = kind == Kind.HORROR;
            schedule(level, delay, () -> playThunder(level, player, volume, pitch, big, close, horror));
        }
    }

    private void play(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.playNotifySound(sound, SoundSource.WEATHER, volume, pitch);
    }

    private void playThunder(ServerLevel level, ServerPlayer player, float volume, float pitch, boolean big,
            boolean close, boolean horror) {
        if (player.isRemoved() || player.serverLevel() != level) {
            return;
        }
        play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, volume, pitch);
        if (big) {
            play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0f, pitch * 0.75f);
            play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0f, pitch * 1.3f);
            play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0f, pitch * 0.6f);
            play(player, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.0f, 0.5f);
            play(player, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.0f, 0.35f);
            if (horror) {
                play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0f, 0.3f);
                play(player, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.0f, 0.25f);
            }
        } else if (close) {
            play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0f, pitch * 0.8f);
            play(player, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.0f, 0.6f);
        }

        int echoes = big ? 3 : (close ? 2 : 1);
        RandomSource random = level.getRandom();
        int when = 0;
        for (int i = 1; i <= echoes; i++) {
            when += 8 + random.nextInt(10);
            float echoVolume = Math.max(0.2f, (big ? 1.0f : volume) * (1.0f - 0.22f * i));
            float echoPitch = Math.max(0.3f, pitch * (1.0f - 0.12f * i));
            schedule(level, when, () -> {
                if (!player.isRemoved() && player.serverLevel() == level) {
                    play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, echoVolume, echoPitch);
                }
            });
        }
    }
}
