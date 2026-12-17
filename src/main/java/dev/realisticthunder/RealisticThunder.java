package dev.realisticthunder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.mojang.brigadier.arguments.IntegerArgumentType;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.SkeletonHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

        // master dials
        public static final ModConfigSpec.DoubleValue STRIKE_RATE;
        public static final ModConfigSpec.DoubleValue RARE_EVENTS;
        public static final ModConfigSpec.DoubleValue DANGER;

        // rhythm
        public static final ModConfigSpec.BooleanValue STORM_WAVES;
        public static final ModConfigSpec.DoubleValue DOUBLE_CHANCE;
        public static final ModConfigSpec.DoubleValue TRIPLE_CHANCE;

        // events
        public static final ModConfigSpec.DoubleValue MEGA_CHANCE;
        public static final ModConfigSpec.DoubleValue NEAR_MISS_CHANCE;
        public static final ModConfigSpec.DoubleValue APPROACH_CHANCE;
        public static final ModConfigSpec.DoubleValue SURGE_CHANCE;
        public static final ModConfigSpec.DoubleValue EXTREME_CHANCE;
        public static final ModConfigSpec.DoubleValue EXTREME_DIRECT_CHANCE;

        // danger
        public static final ModConfigSpec.DoubleValue OPEN_FIELD_CHANCE;
        public static final ModConfigSpec.DoubleValue ARMOR_ATTRACT;
        public static final ModConfigSpec.DoubleValue HORROR_CHANCE;
        public static final ModConfigSpec.DoubleValue LIGHTNING_HEARTS;
        public static final ModConfigSpec.BooleanValue MERCY;
        public static final ModConfigSpec.IntValue HUNGER_DRAIN;
        public static final ModConfigSpec.DoubleValue BLIND_SECONDS;
        public static final ModConfigSpec.DoubleValue SLOW_SECONDS;
        public static final ModConfigSpec.DoubleValue FIRE_KEEP_CHANCE;
        public static final ModConfigSpec.DoubleValue BURN_CHANCE;

        // creatures
        public static final ModConfigSpec.DoubleValue CREATURE_TARGET_CHANCE;
        public static final ModConfigSpec.DoubleValue ANIMAL_TARGET_CHANCE;
        public static final ModConfigSpec.DoubleValue ANIMAL_SHIELD;
        public static final ModConfigSpec.BooleanValue PROTECT_PETS;
        public static final ModConfigSpec.BooleanValue PROTECT_NAMED;
        public static final ModConfigSpec.BooleanValue PROTECT_ITEMS;
        public static final ModConfigSpec.DoubleValue TRAP_SCALE;
        public static final ModConfigSpec.IntValue ROD_RADIUS;

        // sound
        public static final ModConfigSpec.BooleanValue WARNING;
        public static final ModConfigSpec.DoubleValue SOUND_SPEED;
        public static final ModConfigSpec.DoubleValue RUMBLE_VOLUME;

        // weather
        public static final ModConfigSpec.DoubleValue RAIN_STRIKE_MINUTES;
        public static final ModConfigSpec.DoubleValue CLEAR_STRIKE_MINUTES;

        static {
            ModConfigSpec.Builder b = new ModConfigSpec.Builder();

            b.push("master");
            STRIKE_RATE = b.comment("How often lightning strikes in a storm. 1.0 = about one strike every 5 s. 2.0 = twice as often.")
                    .defineInRange("strikeRate", 1.0, 0.1, 10.0);
            RARE_EVENTS = b.comment("Multiplies the chance of ALL rare events (mega, near miss, approach, surge, extreme). 0 = none.")
                    .defineInRange("rareEventMultiplier", 1.0, 0.0, 10.0);
            DANGER = b.comment("Multiplies every chance of being hit directly (open field, horror, extreme surge). 0 = never hit directly.")
                    .defineInRange("dangerMultiplier", 1.0, 0.0, 5.0);
            b.pop();

            b.push("rhythm");
            STORM_WAVES = b.comment("Storms swell and calm in cycles of about 3 minutes (each player has their own cycle).")
                    .define("stormWaves", true);
            DOUBLE_CHANCE = b.comment("Chance a strike gets a quick second stroke (about 0.1 s later).")
                    .defineInRange("doubleStrikeChance", 0.35, 0.0, 1.0);
            TRIPLE_CHANCE = b.comment("Chance that a double stroke also gets a third stroke.")
                    .defineInRange("tripleStrikeChance", 0.25, 0.0, 1.0);
            b.pop();

            b.push("events");
            MEGA_CHANCE = b.comment("Mega strike: rapid white flashes and huge layered thunder. 0 = off.")
                    .defineInRange("megaStrikeChance", 0.03, 0.0, 1.0);
            NEAR_MISS_CHANCE = b.comment("Near miss: a loud strike 7-13 blocks from a player that does not hit them. 0 = off.")
                    .defineInRange("nearMissChance", 0.015, 0.0, 1.0);
            APPROACH_CHANCE = b.comment("Approaching storm: a chain of strikes walking toward a player. 0 = off.")
                    .defineInRange("approachChance", 0.01, 0.0, 1.0);
            SURGE_CHANCE = b.comment("Surge: a very fast, wide barrage of strikes for a few seconds. 0 = off.")
                    .defineInRange("surgeChance", 0.05, 0.0, 1.0);
            EXTREME_CHANCE = b.comment("Extreme surge: much longer, faster and worse than a surge. 0 = off.")
                    .defineInRange("extremeSurgeChance", 0.004, 0.0, 1.0);
            EXTREME_DIRECT_CHANCE = b.comment("During an extreme surge, chance per bolt to hit an exposed player directly.")
                    .defineInRange("extremeDirectHitChance", 0.01, 0.0, 1.0);
            b.pop();

            b.push("danger");
            OPEN_FIELD_CHANCE = b.comment("Chance a strike aimed at an exposed player (open field, nothing taller nearby) hits them directly. Water, boats, hills and metal tools raise it.")
                    .defineInRange("openFieldHitChance", 0.20, 0.0, 1.0);
            ARMOR_ATTRACT = b.comment("Extra direct-hit chance for each armor piece an exposed player wears.")
                    .defineInRange("armorAttractBonus", 0.02, 0.0, 0.2);
            HORROR_CHANCE = b.comment("Chance a strike ignores all shelter and hits a player directly, even indoors. 0 = never.")
                    .defineInRange("horrorStrikeChance", 0.012, 0.0, 1.0);
            LIGHTNING_HEARTS = b.comment("Damage a lightning hit does to a player, in hearts (before armor). Vanilla is 2.5.")
                    .defineInRange("lightningDamageHearts", 2.5, 0.5, 20.0);
            MERCY = b.comment("If true, a hit can never take a player below half a heart. Only a hit at half a heart kills.")
                    .define("mercyRule", true);
            HUNGER_DRAIN = b.comment("Hunger points lost by a struck player (2 points = 1 shank, so 4 = 2 shanks). 0 = off.")
                    .defineInRange("hungerDrain", 4, 0, 20);
            BLIND_SECONDS = b.comment("Seconds of flash blindness for a struck player. 0 = off.")
                    .defineInRange("strikeBlindSeconds", 1.0, 0.0, 10.0);
            SLOW_SECONDS = b.comment("Seconds of light slowness (Slowness I) for a struck player. 0 = off.")
                    .defineInRange("strikeSlownessSeconds", 8.0, 0.0, 60.0);
            FIRE_KEEP_CHANCE = b.comment("Chance a bolt may leave fire behind. Never near wood, hay, wool or Farmer's Delight blocks. Fires that were already there are left alone.")
                    .defineInRange("fireKeepChance", 0.06, 0.0, 1.0);
            BURN_CHANCE = b.comment("Chance a struck creature keeps burning. Otherwise the burning is put out.")
                    .defineInRange("burnChance", 0.10, 0.0, 1.0);
            b.pop();

            b.push("creatures");
            CREATURE_TARGET_CHANCE = b.comment("Chance a strike aims at an exposed non-animal creature near the target spot instead of the ground.")
                    .defineInRange("creatureTargetChance", 0.04, 0.0, 1.0);
            ANIMAL_TARGET_CHANCE = b.comment("Same for animals, including modded animals (anything the game classes as a creature or ambient mob).")
                    .defineInRange("animalTargetChance", 0.005, 0.0, 1.0);
            ANIMAL_SHIELD = b.comment("Chance an animal or villager caught in a bolt is shielded (no damage, no transformation).")
                    .defineInRange("animalShield", 0.85, 0.0, 1.0);
            PROTECT_PETS = b.comment("Tamed pets are never struck.")
                    .define("protectTamedPets", true);
            PROTECT_NAMED = b.comment("Creatures with a name tag are never struck.")
                    .define("protectNamedCreatures", true);
            PROTECT_ITEMS = b.comment("Lightning never destroys dropped items (Corpse mod entities are always protected).")
                    .define("protectItems", true);
            TRAP_SCALE = b.comment("Scales the vanilla skeleton horse trap chance. 1.0 = vanilla per strike, 0 = off.")
                    .defineInRange("skeletonTrapScale", 0.25, 0.0, 5.0);
            ROD_RADIUS = b.comment("Lightning rods within this many blocks of a strike attract it (vanilla is 128).")
                    .defineInRange("lightningRodRadius", 128, 0, 512);
            b.pop();

            b.push("sound");
            WARNING = b.comment("Rising rumbles when a thunderstorm begins and fading ones when it ends.")
                    .define("warningRumble", true);
            SOUND_SPEED = b.comment("Speed of the delayed thunder rumble in blocks per second. Real sound is 343 (almost no delay); lower = longer delay.")
                    .defineInRange("rumbleSoundSpeed", 30.0, 5.0, 343.0);
            RUMBLE_VOLUME = b.comment("Volume multiplier for the extra rumble sounds (1.0 = full).")
                    .defineInRange("rumbleVolume", 1.0, 0.1, 1.0);
            b.pop();

            b.push("weather");
            RAIN_STRIKE_MINUTES = b.comment("During plain rain (no thunderstorm), one far strike about every this many minutes. 0 = off.")
                    .defineInRange("rainStrikeMinutes", 3.0, 0.0, 60.0);
            CLEAR_STRIKE_MINUTES = b.comment("In clear weather, one very rare far strike about every this many minutes. 0 = off.")
                    .defineInRange("clearSkyStrikeMinutes", 25.0, 0.0, 240.0);
            b.pop();

            SPEC = b.build();
        }
    }

    private enum Kind {
        NORMAL, MEGA, HORROR
    }

    private record Task(ServerLevel level, long due, boolean strike, Runnable run) {
    }

    private static final class Surge {
        long start;
        long end;
        long next;
        boolean extreme;
        boolean forced;
    }

    private static final int[] MEGA_DELAYS = {1, 2, 4, 5, 7, 9, 10, 12};
    private static final double MIN_DIST = 12.0;
    private static final double MAX_DIST = 140.0;
    private static final int MAX_RUMBLE_DELAY_TICKS = 20 * 10;

    private final List<Task> tasks = new ArrayList<>();
    private final Map<ServerLevel, Long> nextStrike = new HashMap<>();
    private final Map<ServerLevel, Surge> surges = new HashMap<>();
    private final Set<ServerLevel> stormFlag = new HashSet<>();
    private final Map<ServerLevel, Long> precursor = new HashMap<>();
    private final Map<ServerLevel, Boolean> precursorMode = new HashMap<>();
    private final Map<ServerLevel, Double> phases = new HashMap<>();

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
        stormFlag.clear();
        precursor.clear();
        precursorMode.clear();
        phases.clear();
    }

    // ------------------------------------------------------------------ chance helpers

    private static double rare(double base) {
        return Math.min(1.0, base * Config.RARE_EVENTS.get());
    }

    private static double danger(double base) {
        return Math.min(0.95, base * Config.DANGER.get());
    }

    private static String pct(double value) {
        return String.format("%.1f%%", value * 100.0);
    }

    // ------------------------------------------------------------------ commands

    private void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("realisticthunder")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("strike").executes(ctx -> runTest(ctx.getSource(), "strike", 0)))
                .then(Commands.literal("nearmiss").executes(ctx -> runTest(ctx.getSource(), "nearmiss", 0)))
                .then(Commands.literal("mega").executes(ctx -> runTest(ctx.getSource(), "mega", 0)))
                .then(Commands.literal("horror").executes(ctx -> runTest(ctx.getSource(), "horror", 0)))
                .then(Commands.literal("approach").executes(ctx -> runTest(ctx.getSource(), "approach", 0)))
                .then(Commands.literal("surge")
                        .executes(ctx -> runTest(ctx.getSource(), "surge", 0))
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 600))
                                .executes(ctx -> runTest(ctx.getSource(), "surge",
                                        IntegerArgumentType.getInteger(ctx, "seconds")))))
                .then(Commands.literal("extreme")
                        .executes(ctx -> runTest(ctx.getSource(), "extreme", 0))
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 600))
                                .executes(ctx -> runTest(ctx.getSource(), "extreme",
                                        IntegerArgumentType.getInteger(ctx, "seconds")))))
                .then(Commands.literal("stop").executes(ctx -> runStop(ctx.getSource())))
                .then(Commands.literal("status").executes(ctx -> runStatus(ctx.getSource()))));
    }

    private int runTest(CommandSourceStack source, String what, int seconds) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("Run this command as a player."));
            return 0;
        }
        ServerLevel level = player.serverLevel();
        RandomSource random = level.getRandom();
        long now = level.getGameTime();
        if (!hasWeather(level)) {
            source.sendFailure(Component.literal("This dimension has no weather."));
            return 0;
        }
        switch (what) {
            case "mega" -> megaStrike(level, random, player);
            case "nearmiss" -> nearMiss(level, random, player);
            case "approach" -> approach(level, random, player);
            case "horror" -> {
                BlockPos at = player.blockPosition();
                strikeBolt(level, random, at, Kind.HORROR, true, true);
                scheduleFollowUps(level, random, at);
            }
            case "surge" -> startSurge(level, random, now, false, seconds, true);
            case "extreme" -> startSurge(level, random, now, true, seconds, true);
            default -> {
                double r = random.nextDouble();
                strikeAround(level, random, player, MIN_DIST + (MAX_DIST - MIN_DIST) * r * r, Kind.NORMAL, true);
            }
        }
        source.sendSuccess(() -> Component.literal("Realistic Thunder: " + what), false);
        return 1;
    }

    private int runStop(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        tasks.removeIf(t -> t.level() == level && t.strike());
        Surge surge = surges.get(level);
        if (surge == null) {
            source.sendSuccess(() -> Component.literal("Realistic Thunder: no event was running. Queued strikes cleared."), false);
            return 1;
        }
        endSurge(level, surge);
        source.sendSuccess(() -> Component.literal(surge.forced
                ? "Realistic Thunder: event stopped, forced storm cleared."
                : "Realistic Thunder: event stopped, the storm goes on as usual."), false);
        return 1;
    }

    private int runStatus(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        long now = level.getGameTime();
        Surge s = surges.get(level);
        Long due = nextStrike.get(level);
        String line1 = "Realistic Thunder: thundering=" + level.isThundering()
                + ", raining=" + level.isRaining()
                + ", next strike in " + (due == null ? "-" : Math.max(0L, (due - now) / 20L) + " s")
                + ", event: " + (s == null ? "none"
                        : (s.extreme ? "extreme surge" : "surge") + " ("
                                + Math.max(0L, (s.end - now) / 20L) + " s left"
                                + (s.forced ? ", forced storm" : "") + ")");
        String line2 = "Dials: strikeRate=" + Config.STRIKE_RATE.get()
                + ", rareEvents=" + Config.RARE_EVENTS.get()
                + ", danger=" + Config.DANGER.get();
        String line3 = "Per-strike chances: mega " + pct(rare(Config.MEGA_CHANCE.get()))
                + ", near miss " + pct(rare(Config.NEAR_MISS_CHANCE.get()))
                + ", approach " + pct(rare(Config.APPROACH_CHANCE.get()))
                + ", surge " + pct(rare(Config.SURGE_CHANCE.get()))
                + ", extreme " + pct(rare(Config.EXTREME_CHANCE.get()))
                + ", horror " + pct(danger(Config.HORROR_CHANCE.get()))
                + ", open-field hit " + pct(danger(Config.OPEN_FIELD_CHANCE.get()));
        source.sendSuccess(() -> Component.literal(line1), false);
        source.sendSuccess(() -> Component.literal(line2), false);
        source.sendSuccess(() -> Component.literal(line3), false);
        return 1;
    }

    // ------------------------------------------------------------------ scheduling

    private void schedule(ServerLevel level, int delayTicks, Runnable run) {
        tasks.add(new Task(level, level.getGameTime() + Math.max(1, delayTicks), false, run));
    }

    private void scheduleStrike(ServerLevel level, int delayTicks, Runnable run) {
        tasks.add(new Task(level, level.getGameTime() + Math.max(1, delayTicks), true, run));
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

    // ------------------------------------------------------------------ main tick

    private static boolean hasWeather(ServerLevel level) {
        return level.dimensionType().hasSkyLight() && !level.dimensionType().hasCeiling();
    }

    private void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        runDueTasks(level);
        if (!hasWeather(level)) {
            return;
        }
        RandomSource random = level.getRandom();
        long now = level.getGameTime();
        boolean flag = level.getLevelData().isThundering();
        Surge surge = surges.get(level);
        boolean active = level.isThundering() || (surge != null && flag);

        if (flag) {
            if (stormFlag.add(level) && Config.WARNING.get()) {
                startWarning(level, random);
            }
        } else {
            stormFlag.remove(level);
        }

        if (!active) {
            Long was = nextStrike.remove(level);
            if (surge != null) {
                surges.remove(level);
            }
            if (was != null && Config.WARNING.get()) {
                startFadeOut(level, random);
            }
            precursorTick(level, random, now);
            return;
        }
        precursor.remove(level);
        precursorMode.remove(level);

        if (surge != null) {
            if (now >= surge.end) {
                endSurge(level, surge);
                surge = null;
            } else if (now >= surge.start && now >= surge.next) {
                surgeStrike(level, random, surge, now);
            }
        }
        if (surge != null && surge.extreme) {
            return;
        }

        Long due = nextStrike.get(level);
        if (due == null) {
            if (Config.WARNING.get()) {
                nextStrike.put(level, now + 100 + random.nextInt(160));
            } else {
                nextStrike.put(level, now + nextGap(level, random, now));
            }
            return;
        }
        if (now < due) {
            return;
        }
        nextStrike.put(level, now + nextGap(level, random, now));
        ServerPlayer target = pickPlayer(level, random, now);
        if (target == null) {
            return;
        }
        normalStrike(level, random, target, now);
    }

    private void precursorTick(ServerLevel level, RandomSource random, long now) {
        boolean raining = level.isRaining();
        double minutes = raining ? Config.RAIN_STRIKE_MINUTES.get() : Config.CLEAR_STRIKE_MINUTES.get();
        if (minutes <= 0.0) {
            precursor.remove(level);
            precursorMode.remove(level);
            return;
        }
        Boolean wasRaining = precursorMode.put(level, raining);
        Long due = precursor.get(level);
        if (due == null || wasRaining == null || wasRaining != raining) {
            precursor.put(level, now + precursorGap(random, minutes));
            return;
        }
        if (now < due) {
            return;
        }
        precursor.put(level, now + precursorGap(random, minutes));
        ServerPlayer p = pickPlayer(level, random, now);
        if (p == null) {
            return;
        }
        strikeAround(level, random, p, 60.0 + random.nextDouble() * 60.0, Kind.NORMAL, true);
    }

    private static int precursorGap(RandomSource random, double minutes) {
        return (int) Math.max(200.0, minutes * 1200.0 * (0.4 + random.nextDouble() * 1.2));
    }

    private double waveIntensity(ServerLevel level, long now) {
        if (!Config.STORM_WAVES.get()) {
            return 1.0;
        }
        double phase = phases.computeIfAbsent(level, l -> level.getRandom().nextDouble() * Math.PI * 2.0);
        return 1.0 + 0.5 * Math.sin(now / 3600.0 * Math.PI * 2.0 + phase);
    }

    private double playerIntensity(ServerPlayer player, long now) {
        if (!Config.STORM_WAVES.get()) {
            return 1.0;
        }
        double phase = (player.getUUID().hashCode() & 0xFFFF) / 65535.0 * Math.PI * 2.0;
        return 1.0 + 0.5 * Math.sin(now / 3600.0 * Math.PI * 2.0 + phase);
    }

    /** Each player has their own storm cycle, so busier players are picked a little more often. */
    private ServerPlayer pickPlayer(ServerLevel level, RandomSource random, long now) {
        List<ServerPlayer> all = level.players();
        if (all.isEmpty()) {
            return null;
        }
        double total = 0.0;
        for (ServerPlayer p : all) {
            total += playerIntensity(p, now);
        }
        double roll = random.nextDouble() * total;
        for (ServerPlayer p : all) {
            roll -= playerIntensity(p, now);
            if (roll <= 0.0) {
                return p;
            }
        }
        return all.get(all.size() - 1);
    }

    private int nextGap(ServerLevel level, RandomSource random, long now) {
        double roll = random.nextDouble();
        int base;
        if (roll < 0.15) {
            base = 160 + random.nextInt(141);
        } else if (roll < 0.30) {
            base = 15 + random.nextInt(36);
        } else {
            base = 40 + random.nextInt(101);
        }
        return (int) Math.max(1.0, base / (Config.STRIKE_RATE.get() * waveIntensity(level, now)));
    }

    // ------------------------------------------------------------------ warning sounds

    private void startWarning(ServerLevel level, RandomSource random) {
        float master = Config.RUMBLE_VOLUME.get().floatValue();
        int[] delays = {20, 110 + random.nextInt(40), 210 + random.nextInt(50), 300 + random.nextInt(60)};
        float[] vols = {0.7f, 0.85f, 1.0f, 1.0f};
        for (int i = 0; i < delays.length; i++) {
            float vol = vols[i] * master;
            float pitch = 0.5f + random.nextFloat() * 0.1f;
            boolean layered = i >= 2;
            schedule(level, delays[i], () -> {
                for (ServerPlayer p : level.players()) {
                    play(p, SoundEvents.LIGHTNING_BOLT_THUNDER, vol, pitch);
                    if (layered) {
                        play(p, SoundEvents.LIGHTNING_BOLT_THUNDER, vol, pitch + 0.15f);
                    }
                }
            });
        }
    }

    private void startFadeOut(ServerLevel level, RandomSource random) {
        float master = Config.RUMBLE_VOLUME.get().floatValue();
        int[] delays = {20, 110 + random.nextInt(50)};
        float[] vols = {0.6f, 0.4f};
        for (int i = 0; i < delays.length; i++) {
            float vol = vols[i] * master;
            float pitch = 0.5f + random.nextFloat() * 0.1f;
            schedule(level, delays[i], () -> {
                for (ServerPlayer p : level.players()) {
                    play(p, SoundEvents.LIGHTNING_BOLT_THUNDER, vol, pitch);
                }
            });
        }
    }

    private void startExtremeWarning(ServerLevel level) {
        float master = Config.RUMBLE_VOLUME.get().floatValue();
        int[] delays = {5, 25, 45};
        float[] vols = {0.8f, 0.9f, 1.0f};
        for (int i = 0; i < delays.length; i++) {
            float vol = vols[i] * master;
            float pitch = 0.5f + 0.06f * i;
            schedule(level, delays[i], () -> {
                for (ServerPlayer p : level.players()) {
                    play(p, SoundEvents.LIGHTNING_BOLT_THUNDER, vol, pitch);
                    play(p, SoundEvents.LIGHTNING_BOLT_THUNDER, vol, pitch + 0.2f);
                }
            });
        }
    }

    // ------------------------------------------------------------------ surges

    private void startSurge(ServerLevel level, RandomSource random, long now, boolean extreme, int seconds,
            boolean fromCommand) {
        int ticks = seconds > 0 ? seconds * 20 : (extreme ? 300 + random.nextInt(301) : 60 + random.nextInt(121));
        Surge s = new Surge();
        s.extreme = extreme;
        if (fromCommand && !level.getLevelData().isThundering()) {
            level.setWeatherParameters(0, ticks + 400, true, true);
            s.forced = true;
        }
        long lead = s.forced ? 120L : 0L;
        if (extreme) {
            lead = Math.max(lead, 60L);
            startExtremeWarning(level);
        }
        s.start = now + lead + 1;
        s.next = s.start;
        s.end = s.start + ticks;
        surges.put(level, s);
    }

    private void endSurge(ServerLevel level, Surge surge) {
        surges.remove(level);
        if (surge.forced) {
            level.setWeatherParameters(6000 + level.getRandom().nextInt(6000), 0, false, false);
        }
    }

    private void surgeStrike(ServerLevel level, RandomSource random, Surge surge, long now) {
        surge.next = now + (surge.extreme ? 1 + random.nextInt(4) : 2 + random.nextInt(7));
        ServerPlayer p = pickPlayer(level, random, now);
        if (p == null) {
            return;
        }
        boolean sound = random.nextInt(surge.extreme ? 5 : 3) == 0;
        if (!surge.extreme) {
            strikeAround(level, random, p, 15.0 + random.nextDouble() * 155.0, Kind.NORMAL, sound);
            return;
        }
        double roll = random.nextDouble();
        if (!p.isSpectator() && random.nextDouble() < danger(Config.EXTREME_DIRECT_CHANCE.get())
                && isExposed(level, p)) {
            strikeBolt(level, random, p.blockPosition(), Kind.NORMAL, true, true);
        } else if (roll < 0.04) {
            strikeAround(level, random, p, 10.0 + random.nextDouble() * 18.0, Kind.MEGA, true);
        } else if (roll < 0.16) {
            megaStrike(level, random, p);
        } else {
            strikeAround(level, random, p, 15.0 + random.nextDouble() * 205.0, Kind.NORMAL, sound);
        }
    }

    // ------------------------------------------------------------------ strike types

    private void normalStrike(ServerLevel level, RandomSource random, ServerPlayer target, long now) {
        if (!surges.containsKey(level)) {
            double roll = random.nextDouble();
            double extremeChance = rare(Config.EXTREME_CHANCE.get());
            if (roll < extremeChance) {
                startSurge(level, random, now, true, 0, false);
                return;
            }
            if (roll < extremeChance + rare(Config.SURGE_CHANCE.get())) {
                startSurge(level, random, now, false, 0, false);
            }
        }

        if (!target.isSpectator()) {
            if (random.nextDouble() < danger(Config.HORROR_CHANCE.get())) {
                BlockPos at = target.blockPosition();
                strikeBolt(level, random, at, Kind.HORROR, true, true);
                scheduleFollowUps(level, random, at);
                return;
            }
            if (isExposed(level, target)) {
                int armorPieces = 0;
                for (ItemStack armor : target.getArmorSlots()) {
                    if (!armor.isEmpty()) {
                        armorPieces++;
                    }
                }
                double base = Config.OPEN_FIELD_CHANCE.get() + armorPieces * Config.ARMOR_ATTRACT.get();
                double hitChance = danger(base * exposureBoost(level, target));
                if (random.nextDouble() < hitChance) {
                    BlockPos at = target.blockPosition();
                    strikeBolt(level, random, at, Kind.NORMAL, true, true);
                    scheduleFollowUps(level, random, at);
                    return;
                }
            }
            if (random.nextDouble() < rare(Config.NEAR_MISS_CHANCE.get())) {
                nearMiss(level, random, target);
                return;
            }
            if (random.nextDouble() < rare(Config.APPROACH_CHANCE.get())) {
                approach(level, random, target);
                return;
            }
        }

        if (random.nextDouble() < rare(Config.MEGA_CHANCE.get())) {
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

    private void megaStrike(ServerLevel level, RandomSource random, ServerPlayer target) {
        BlockPos hit = strikeAround(level, random, target, 30.0 + random.nextDouble() * 40.0, Kind.MEGA, true);
        if (hit == null) {
            return;
        }
        for (int d : MEGA_DELAYS) {
            BlockPos near = jitter(hit, 3, random);
            int delay = d + random.nextInt(2);
            scheduleStrike(level, delay, () -> strikeBolt(level, random, near, Kind.NORMAL, false, false));
        }
    }

    private void nearMiss(ServerLevel level, RandomSource random, ServerPlayer target) {
        strikeAround(level, random, target, 7.0 + random.nextDouble() * 6.0, Kind.MEGA, true);
    }

    /** A chain of strikes walking toward the player, ending in one huge crack. */
    private void approach(ServerLevel level, RandomSource random, ServerPlayer target) {
        double angle = random.nextDouble() * Math.PI * 2.0;
        int count = 6 + random.nextInt(4);
        double startDist = 150.0;
        double endDist = 45.0;
        int when = 0;
        for (int i = 0; i < count; i++) {
            double t = i / (double) (count - 1);
            double dist = startDist + (endDist - startDist) * t;
            double a = angle + (random.nextDouble() - 0.5) * 0.25;
            int x = (int) Math.floor(target.getX() + Math.cos(a) * dist);
            int z = (int) Math.floor(target.getZ() + Math.sin(a) * dist);
            BlockPos column = new BlockPos(x, 0, z);
            boolean last = i == count - 1;
            boolean sound = last || i % 2 == 0;
            when += 14 + random.nextInt(18);
            scheduleStrike(level, when,
                    () -> strikeBolt(level, random, column, last ? Kind.MEGA : Kind.NORMAL, false, sound));
        }
    }

    private void scheduleFollowUps(ServerLevel level, RandomSource random, BlockPos hit) {
        if (random.nextDouble() >= Config.DOUBLE_CHANCE.get()) {
            return;
        }
        int d1 = 1 + random.nextInt(3);
        BlockPos second = jitter(hit, 3, random);
        scheduleStrike(level, d1, () -> strikeBolt(level, random, second, Kind.NORMAL, false, false));
        if (random.nextDouble() < Config.TRIPLE_CHANCE.get()) {
            int d2 = d1 + 1 + random.nextInt(3);
            BlockPos third = jitter(hit, 3, random);
            scheduleStrike(level, d2, () -> strikeBolt(level, random, third, Kind.NORMAL, false, false));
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

    // ------------------------------------------------------------------ exposure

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

    private static double exposureBoost(ServerLevel level, ServerPlayer player) {
        double m = 1.0;
        if (player.isInWater()) {
            m *= 1.5;
        }
        if (player.getVehicle() instanceof Boat) {
            m *= 1.4;
        }
        if (isOnHill(level, player)) {
            m *= 1.3;
        }
        if (isHoldingMetal(player)) {
            m *= 1.25;
        }
        if (player.getMainHandItem().is(Items.LIGHTNING_ROD) || player.getOffhandItem().is(Items.LIGHTNING_ROD)) {
            m *= 1.6;
        }
        return m;
    }

    private static boolean isOnHill(ServerLevel level, ServerPlayer player) {
        BlockPos pos = player.blockPosition();
        int count = 0;
        double sum = 0.0;
        for (int i = 0; i < 8; i++) {
            double a = i * (Math.PI / 4.0);
            int x = (int) Math.floor(pos.getX() + Math.cos(a) * 20.0);
            int z = (int) Math.floor(pos.getZ() + Math.sin(a) * 20.0);
            if (!level.isLoaded(new BlockPos(x, pos.getY(), z))) {
                continue;
            }
            sum += level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            count++;
        }
        return count > 0 && pos.getY() - sum / count >= 6.0;
    }

    private static boolean isHoldingMetal(ServerPlayer player) {
        return isMetalTool(player.getMainHandItem()) || isMetalTool(player.getOffhandItem());
    }

    private static boolean isMetalTool(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        boolean tool = stack.is(ItemTags.SWORDS) || stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.AXES)
                || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES);
        if (!tool) {
            return false;
        }
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        return path.contains("iron") || path.contains("gold") || path.contains("diamond")
                || path.contains("netherite") || path.contains("copper") || path.contains("steel");
    }

    // ------------------------------------------------------------------ creatures

    /** Animals and ambient mobs, including modded ones, are recognised by the game's own mob category. */
    private static boolean isLivestockLike(Entity entity) {
        if (entity instanceof Animal || entity instanceof AbstractVillager) {
            return true;
        }
        MobCategory c = entity.getType().getCategory();
        return c == MobCategory.CREATURE || c == MobCategory.AMBIENT || c == MobCategory.WATER_CREATURE
                || c == MobCategory.WATER_AMBIENT || c == MobCategory.UNDERGROUND_WATER_CREATURE
                || c == MobCategory.AXOLOTLS;
    }

    // ------------------------------------------------------------------ strike core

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
            double chance = isLivestockLike(chosen) ? Config.ANIMAL_TARGET_CHANCE.get()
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
            if (!level.isPositionEntityTicking(pos)) {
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

        // remember fires that were already burning so they are never put out by the cleanup
        Set<Long> existingFire = new HashSet<>();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, -2, -2), at.offset(2, 3, 2))) {
            if (level.getBlockState(p).is(BlockTags.FIRE)) {
                existingFire.add(p.asLong());
            }
        }
        level.addFreshEntity(bolt);

        if (!trap) {
            boolean keep = random.nextDouble() < Config.FIRE_KEEP_CHANCE.get();
            BlockPos fireAt = at;
            int[] times = {2, 12, 24, 36};
            for (int t : times) {
                schedule(level, t, () -> clearFire(level, fireAt, keep, existingFire));
            }
        }
        if (withSound) {
            rumble(level, random, at, kind);
        }
        return at;
    }

    // ------------------------------------------------------------------ fire

    private static void clearFire(ServerLevel level, BlockPos center, boolean keepSome, Set<Long> existing) {
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 3, 2))) {
            if (existing.contains(p.asLong())) {
                continue;
            }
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

    // ------------------------------------------------------------------ hits and damage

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
        if (entity instanceof LivingEntity && !(entity instanceof Player) && entity.hasCustomName()
                && Config.PROTECT_NAMED.get()) {
            event.setCanceled(true);
            return;
        }
        if (isLivestockLike(entity) && random.nextDouble() < Config.ANIMAL_SHIELD.get()) {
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
            double slow = Config.SLOW_SECONDS.get();
            if (slow > 0.0) {
                BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.withDefaultNamespace("slowness"))
                        .ifPresent(h -> player.addEffect(new MobEffectInstance(h, (int) (slow * 20.0), 0)));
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

    // ------------------------------------------------------------------ rumble

    private void rumble(ServerLevel level, RandomSource random, BlockPos strike, Kind kind) {
        boolean big = kind != Kind.NORMAL;
        double range = big ? 400.0 : 300.0;
        double speed = Config.SOUND_SPEED.get();
        float master = Config.RUMBLE_VOLUME.get().floatValue();
        for (ServerPlayer player : level.players()) {
            double d = Math.sqrt(player.distanceToSqr(strike.getX() + 0.5, strike.getY(), strike.getZ() + 0.5));
            if (d > range) {
                continue;
            }
            int delay = (int) Math.min(MAX_RUMBLE_DELAY_TICKS, d / speed * 20.0);
            float farVolume = (float) Math.max(0.45, 1.6 - d / 120.0);
            float volume = (big ? 1.0f : farVolume) * master;
            float pitch = big ? 0.5f : 0.5f + random.nextFloat() * 0.15f;
            boolean close = d < 45.0;
            boolean horror = kind == Kind.HORROR;
            schedule(level, delay, () -> playThunder(level, player, volume, pitch, big, close, horror, master));
        }
    }

    private void play(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.playNotifySound(sound, SoundSource.WEATHER, volume, pitch);
    }

    private void playThunder(ServerLevel level, ServerPlayer player, float volume, float pitch, boolean big,
            boolean close, boolean horror, float master) {
        if (player.isRemoved() || player.serverLevel() != level) {
            return;
        }
        play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, volume, pitch);
        if (big) {
            play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, master, 0.5f);
            play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, master, 0.62f);
            play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, master, 0.78f);
            play(player, SoundEvents.LIGHTNING_BOLT_IMPACT, master, 0.5f);
            play(player, SoundEvents.LIGHTNING_BOLT_IMPACT, master, 0.65f);
            if (horror) {
                play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, master, 0.5f);
                play(player, SoundEvents.LIGHTNING_BOLT_IMPACT, master, 0.5f);
            }
        } else if (close) {
            play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, master, pitch + 0.12f);
            play(player, SoundEvents.LIGHTNING_BOLT_IMPACT, master, 0.55f);
        }

        // rolling thunder: irregular peals that fade out
        int peals = big ? 4 : (close ? 2 : 1);
        RandomSource random = level.getRandom();
        int when = 0;
        for (int i = 1; i <= peals; i++) {
            when += big ? 14 + random.nextInt(22) : 8 + random.nextInt(10);
            float pealVolume = Math.max(0.25f, (big ? master : volume) * (1.0f - 0.18f * i));
            float pealPitch = Math.max(0.5f, pitch + (random.nextFloat() - 0.5f) * 0.12f);
            schedule(level, when, () -> {
                if (!player.isRemoved() && player.serverLevel() == level) {
                    play(player, SoundEvents.LIGHTNING_BOLT_THUNDER, pealVolume, pealPitch);
                }
            });
        }
    }
}
