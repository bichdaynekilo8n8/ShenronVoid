package com.bich.shenron.command;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverCombatController;
import com.bich.shenron.combat.LindverTacticalAI;
import com.bich.shenron.combat.LindverRageSystem;
import com.bich.shenron.combat.ShenronPhase3SkillSystem;
import com.bich.shenron.combat.ShenronPhase4Controller;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ai.ShenronPhase2CombatGoal;
import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.world.fracture.GuardianCommands;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

/** OP-only development and fight-management commands under /sv. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ShenronVoidCommands {
    private static final double SEARCH_RANGE = 192.0D;
    private static final String DEBUG_HITBOX_TAG = "ShenronVoidDebugHitbox";
    private static final String[] SHENRON_SKILLS = java.util.stream.Stream.concat(
            java.util.stream.Stream.of("void_slash", "abyss_strike", "void_pulse", "phase1_heal",
                    "void_teleport", "abyss_nova", "void_grasp", "dark_meteor",
                    "counter_burst", "shadow_clones"),
            java.util.stream.Stream.concat(
                    java.util.Arrays.stream(numberedTestSkills()),
                    java.util.stream.IntStream.rangeClosed(1, numberedTestSkills().length).filter(id -> id != 4)
                            .mapToObj(Integer::toString)))
            .filter(name -> !name.isEmpty()).distinct().toArray(String[]::new);
    private static final Map<UUID, AnalysisSession> ANALYSES = new HashMap<>();
    private static final Map<UUID, SkillTestSession> SKILL_TESTS = new HashMap<>();

    private ShenronVoidCommands() { }

    private static final class AnalysisSession {
        final CommandSourceStack source;
        final long endTime;
        final int[] counts = new int[15];
        long observedCounter;

        AnalysisSession(CommandSourceStack source, LindverEntity lindver, long endTime) {
            this.source = source;
            this.endTime = endTime;
            this.observedCounter = LindverCombatController.getAttackChoiceCounter(lindver);
        }
    }

    private static final class SkillTestSession {
        final CommandSourceStack source;
        int nextSkill = 1;
        int skipped;
        long nextAttemptTime;

        SkillTestSession(CommandSourceStack source, long now) {
            this.source = source;
            this.nextAttemptTime = now;
        }
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("sv")
                .requires(source -> source.hasPermission(2));

        root.executes(context -> help(context.getSource()));
        root.then(Commands.literal("help").executes(context -> help(context.getSource())));
        addImmortalCommands(root);
        var summon = Commands.literal("summon")
                .then(Commands.literal("shenron").executes(ShenronVoidCommands::summonShenron))
                .then(Commands.literal("lindver").executes(ShenronVoidCommands::summonLindver));
        GuardianCommands.register(root, summon);
        root.then(summon);
        root.then(Commands.literal("ritual")
                .then(Commands.literal("start").executes(context -> startCovenant(context.getSource())))
                .then(Commands.literal("cancel").executes(context -> cancelCovenant(context.getSource()))));

        root.then(Commands.literal("boss")
                .then(Commands.literal("info")
                        .executes(context -> bossInfo(context, null))
                        .then(Commands.argument("boss", EntityArgument.entity())
                                .executes(context -> bossInfo(context,
                                        EntityArgument.getEntity(context, "boss")))))
                .then(Commands.literal("reset")
                        .executes(context -> bossReset(context, null))
                        .then(Commands.argument("boss", EntityArgument.entity())
                                .executes(context -> bossReset(context,
                                        EntityArgument.getEntity(context, "boss")))))
                .then(Commands.literal("despawn")
                        .executes(context -> bossDespawn(context, null))
                        .then(Commands.argument("boss", EntityArgument.entity())
                                .executes(context -> bossDespawn(context,
                                        EntityArgument.getEntity(context, "boss"))))));

        root.then(Commands.literal("phase")
                .then(Commands.argument("phase", IntegerArgumentType.integer(1, 5))
                        .executes(context -> phase(context, null))
                        .then(Commands.argument("boss", EntityArgument.entity())
                                .executes(context -> phase(context,
                                        EntityArgument.getEntity(context, "boss"))))));

        root.then(Commands.literal("skill")
                .then(Commands.argument("name", StringArgumentType.word())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(SHENRON_SKILLS, builder))
                        .executes(context -> shenronSkill(context, null))
                        .then(Commands.argument("boss", EntityArgument.entity())
                                .executes(context -> shenronSkill(context, EntityArgument.getEntity(context, "boss")))))
                .then(Commands.literal("list").executes(context -> phaseFiveSkillList(context.getSource())))
                .then(Commands.literal("shenron")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests((context, builder) ->
                                        SharedSuggestionProvider.suggest(SHENRON_SKILLS, builder))
                                .executes(context -> shenronSkill(context, null))
                                .then(Commands.argument("boss", EntityArgument.entity())
                                        .executes(context -> shenronSkill(context,
                                                EntityArgument.getEntity(context, "boss"))))))
                .then(Commands.literal("lindver")
                        .then(Commands.argument("number", IntegerArgumentType.integer(1, 14))
                                .executes(context -> lindverSkill(context, null))
                                .then(Commands.argument("boss", EntityArgument.entity())
                                        .executes(context -> lindverSkill(context,
                                                EntityArgument.getEntity(context, "boss"))))))
                .then(Commands.literal("cooldown")
                        .then(Commands.literal("reset")
                                .executes(context -> cooldownReset(context, null))
                                .then(Commands.argument("boss", EntityArgument.entity())
                                        .executes(context -> cooldownReset(context,
                                                EntityArgument.getEntity(context, "boss")))))));

        root.then(Commands.literal("ai")
                .then(Commands.literal("target")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> aiTarget(context, null))
                                .then(Commands.argument("boss", EntityArgument.entity())
                                        .executes(context -> aiTarget(context,
                                                EntityArgument.getEntity(context, "boss"))))))
                .then(Commands.literal("weights")
                        .executes(context -> aiWeights(context, null))
                        .then(Commands.argument("boss", EntityArgument.entity())
                                .executes(context -> aiWeights(context,
                                        EntityArgument.getEntity(context, "boss")))))
                .then(Commands.literal("analyze")
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 3600))
                                .executes(context -> aiAnalyze(context, null))
                                .then(Commands.argument("boss", EntityArgument.entity())
                                        .executes(context -> aiAnalyze(context,
                                                EntityArgument.getEntity(context, "boss")))))));

        root.then(Commands.literal("rage")
                .then(Commands.literal("set")
                        .then(Commands.argument("amount", IntegerArgumentType.integer(0, 100))
                                .executes(context -> rageSet(context, null))
                                .then(Commands.argument("boss", EntityArgument.entity())
                                        .executes(context -> rageSet(context,
                                                EntityArgument.getEntity(context, "boss")))))));

        root.then(Commands.literal("ultimate")
                .then(Commands.literal("lindver")
                        .executes(context -> ultimate(context, null))
                        .then(Commands.argument("boss", EntityArgument.entity())
                                .executes(context -> ultimate(context,
                                        EntityArgument.getEntity(context, "boss"))))));

        root.then(Commands.literal("debug")
                .then(Commands.literal("hitbox")
                        .then(Commands.literal("on").executes(context -> debugHitbox(context, true)))
                        .then(Commands.literal("off").executes(context -> debugHitbox(context, false)))));

        root.then(Commands.literal("test")
                .then(Commands.literal("skills")
                        .then(Commands.literal("all")
                                .executes(context -> testAllSkills(context, null))
                                .then(Commands.argument("boss", EntityArgument.entity())
                                        .executes(context -> testAllSkills(context,
                                                EntityArgument.getEntity(context, "boss")))))));

        event.getDispatcher().register(root);
    }

    private static int help(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("/sv summon shenron|lindver; /sv summon warden|wither|ender_dragon [player]; /sv relic [player]; /sv ritual start|cancel; /sv phase <1-5> [boss]; "
                + "/sv boss info|reset|despawn [boss]; /sv skill <1-37|name> [boss]; "
                + "/sv skill shenron <ID|name> [boss]; /sv skill lindver <1-14> [boss]; /sv skill list; "
                + "/sv skill cooldown reset [boss]; /sv immortal [lindver|player] on|off [entity]; "
                + "/sv immortal status [entity]; /sv ai target|weights|analyze; /sv rage set <0-100>; "
                + "/sv ultimate lindver; /sv debug hitbox on|off; /sv test skills all. OP level 2 required."), false);
        return 1;
    }

    private static void addImmortalCommands(LiteralArgumentBuilder<CommandSourceStack> root) {
        var immortal = Commands.literal("immortal");
        for (String kind : new String[]{"shenron", "lindver", "player"}) {
            var branch = Commands.literal(kind);
            for (boolean enabled : new boolean[]{true, false}) {
                var toggle = Commands.literal(enabled ? "on" : "off")
                        .executes(c -> immortal(c, kind, enabled, null))
                        .then(Commands.argument("entity", EntityArgument.entity())
                                .executes(c -> immortal(c, kind, enabled, EntityArgument.getEntity(c, "entity"))));
                branch.then(toggle);
                if (kind.equals("shenron")) immortal.then(Commands.literal(enabled ? "on" : "off")
                        .executes(c -> immortal(c, kind, enabled, null))
                        .then(Commands.argument("entity", EntityArgument.entity())
                                .executes(c -> immortal(c, kind, enabled, EntityArgument.getEntity(c, "entity")))));
            }
            immortal.then(branch);
        }
        immortal.then(Commands.literal("status").executes(c -> immortalStatus(c, null))
                .then(Commands.argument("entity", EntityArgument.entity())
                        .executes(c -> immortalStatus(c, EntityArgument.getEntity(c, "entity")))));
        root.then(immortal);
    }

    private static int immortal(CommandContext<CommandSourceStack> context, String kind,
                                boolean enabled, Entity explicit) throws CommandSyntaxException {
        var source = context.getSource();
        Entity entity = explicit != null ? explicit : kind.equals("player") ? source.getPlayerOrException()
                : kind.equals("lindver") ? resolveLindver(source, null) : resolveShenron(source, null);
        if (!(entity instanceof LivingEntity living)) return fail(source, "No living entity selected.");
        CommandImmortality.set(living, enabled);
        return success(source, "Immortal " + (enabled ? "ON" : "OFF") + ": " + living.getUUID());
    }

    private static int immortalStatus(CommandContext<CommandSourceStack> context, Entity explicit) {
        var source = context.getSource();
        if (explicit instanceof LivingEntity living) return reportImmortal(source, living);
        if (explicit != null) return fail(source, "Selected entity is not living.");
        int found = 0;
        ShenronBossEntity shenron = resolveShenron(source, null);
        LindverEntity lindver = resolveLindver(source, null);
        if (shenron != null) found += reportImmortal(source, shenron);
        if (lindver != null) found += reportImmortal(source, lindver);
        if (source.getEntity() instanceof LivingEntity living) found += reportImmortal(source, living);
        return found > 0 ? 1 : fail(source, "No living entity found.");
    }
    private static int reportImmortal(CommandSourceStack source, LivingEntity entity) {
        var tag = entity.getPersistentData();
        source.sendSuccess(() -> Component.literal(entity.getName().getString() + " " + entity.getUUID()
                + " immortal=" + CommandImmortality.enabled(entity) + " HP=" + entity.getHealth()
                + " lastIncoming=" + tag.getFloat("ShenronImmortalLastIncoming")
                + " lastDamage=" + tag.getFloat("ShenronImmortalLastDamage")
                + " totalDamage=" + tag.getDouble("ShenronImmortalTotalDamage")), false);
        return 1;
    }

    private static int summonShenron(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerLevel level = source.getLevel();
        if (com.bich.shenron.world.altar.AltarEncounter.contains(level, net.minecraft.core.BlockPos.containing(source.getPosition()))) {
            return startCovenant(source);
        }
        ShenronBossEntity boss = ModEntities.SHENRON.get().create(level);
        if (boss == null) return fail(source, "Không thể tạo Shenron.");
        Vec3 at = source.getPosition();
        boss.moveTo(at.x, at.y, at.z, source.getRotation().y, 0.0F);
        if (!level.addFreshEntity(boss)) return fail(source, "Không thể thêm Shenron vào thế giới.");
        return success(source, "Đã triệu hồi Shenron (Phase 1). UUID: " + boss.getUUID());
    }

    private static int startCovenant(CommandSourceStack source) {
        var result = com.bich.shenron.world.altar.AltarCovenant.begin(source.getLevel(), source.getPlayer(), source.getRotation().y);
        if (result == com.bich.shenron.world.altar.AltarCovenant.Result.STARTED) {
            source.sendSuccess(result::message, false);
            return 1;
        }
        source.sendFailure(result.message());
        return 0;
    }

    private static int cancelCovenant(CommandSourceStack source) {
        if (com.bich.shenron.world.altar.AltarCovenant.cancel(source.getLevel())) {
            source.sendSuccess(() -> Component.translatable("message.shenronvoid.covenant.cancelled"), false);
            return 1;
        }
        source.sendFailure(Component.translatable("message.shenronvoid.covenant.inactive"));
        return 0;
    }

    private static int summonLindver(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerLevel level = source.getLevel();
        LindverEntity lindver = ModEntities.LINDVER.get().create(level);
        if (lindver == null) return fail(source, "Không thể tạo Lindver.");
        Vec3 at = source.getPosition();
        lindver.moveTo(at.x, at.y, at.z, source.getRotation().y, 0.0F);
        LindverCombatController.configureStandalone(lindver);
        if (!level.addFreshEntity(lindver)) return fail(source, "Không thể thêm Lindver vào thế giới.");
        return success(source, "Đã triệu hồi Lindver độc lập (1000 HP). UUID: "
                + lindver.getUUID());
    }

    private static int bossInfo(CommandContext<CommandSourceStack> context, Entity explicit) {
        CommandSourceStack source = context.getSource();
        Entity boss = resolveCombatBoss(source, explicit);
        if (boss instanceof ShenronBossEntity shenron) {
            String target = shenron.getTarget() == null ? "không có"
                    : shenron.getTarget().getName().getString();
            String skill = ShenronPhase2CombatGoal.getActiveSkillName(shenron);
            if (shenron.isComboAttackActive()) skill = "COMBO/PHASE1_ATTACK";
            return success(source, String.format(Locale.ROOT,
                    "Shenron %s | Phase %d | HP %.1f/%.1f | Khiên %.1f/%.1f | Target %s | Skill %s",
                    shenron.getUUID(), shenron.getCombatPhase(), shenron.getHealth(),
                    shenron.getMaxHealth(), shenron.getShield(), shenron.getMaxShield(),
                    target, skill)
                    + (shenron.isPhase4()
                        ? shenron.getPhaseFourLindver() == null ? " | Lindver chưa tải"+LindverTacticalAI.describePursuit(source.getLevel(),shenron.getPhaseFourLindverUUID())
                            : LindverCombatController.describeCombatState(shenron.getPhaseFourLindver())
                                + LindverTacticalAI.describePursuit(shenron.getPhaseFourLindver())
                        : ""));
        }
        if (boss instanceof LindverEntity lindver) {
            String target = lindver.getTarget() == null ? "không có"
                    : lindver.getTarget().getName().getString();
            float hp = lindver.getHealth();
            float max = lindver.getMaxHealth();
            float shield = lindver.getBossShield();
            float maxShield = lindver.getBossMaxShield();
            return success(source, String.format(Locale.ROOT,
                    "Lindver %s | %s | HP %.1f/%.1f | Khiên %.1f/%.1f | Rage %d | Target %s | Skill %s",
                    lindver.getUUID(), lindver.isPhaseFourBoss() ? "độc lập — triệu hồi Phase 4" : "độc lập",
                    hp, max, shield, maxShield, LindverRageSystem.getRage(lindver), target,
                    LindverCombatController.getCurrentSkillName(lindver))
                    + LindverCombatController.describeCombatState(lindver)+LindverTacticalAI.describePursuit(lindver));
        }
        if(explicit==null&&source.getEntity() instanceof ServerPlayer player){
            String pursuit=LindverTacticalAI.describeUnloadedPursuit(source.getLevel(),player.getUUID());
            if(pursuit!=null)return success(source,pursuit);
        }
        return fail(source, "Không tìm thấy Shenron/Lindver hợp lệ trong phạm vi.");
    }

    private static int bossReset(CommandContext<CommandSourceStack> context, Entity explicit) {
        CommandSourceStack source = context.getSource();
        ShenronBossEntity boss = resolveShenron(source, explicit);
        if (boss == null) return fail(source, "Không tìm thấy Shenron để reset.");
        ShenronBossEntity replacement = replaceWithPhaseOne(boss);
        if (replacement == null) return fail(source, "Reset thất bại; không thể tạo Shenron mới.");
        return success(source, "Đã reset trận đấu về Phase 1. UUID mới: "
                + replacement.getUUID());
    }

    private static int bossDespawn(CommandContext<CommandSourceStack> context, Entity explicit) {
        CommandSourceStack source = context.getSource();
        Entity boss = resolveCombatBoss(source, explicit);
        if (boss instanceof LindverEntity lindver) {
            ShenronBossEntity owner = ShenronPhase4Controller.findOwner(lindver);
            if (owner != null) despawnShenron(owner);
            else LindverCombatController.despawnForCommand(lindver);
            return success(source, "Đã xóa boss và các trạng thái phụ thuộc.");
        }
        if (boss instanceof ShenronBossEntity shenron) {
            despawnShenron(shenron);
            return success(source, "Đã xóa Shenron và các thực thể phụ thuộc.");
        }
        return fail(source, "Không tìm thấy boss để xóa.");
    }

    private static int phase(CommandContext<CommandSourceStack> context, Entity explicit) {
        CommandSourceStack source = context.getSource();
        int requested = IntegerArgumentType.getInteger(context, "phase");
        ShenronBossEntity boss = resolveShenron(source, explicit);
        if (boss == null) return fail(source, "Không tìm thấy Shenron.");
        if (boss.isDeathCharging() || boss.isDeathLanding() || boss.isDeathCinematic())
            return fail(source, "Không thể chuyển Phase trong chuỗi chết của Shenron.");
        if (requested == boss.getCombatPhase() && !boss.isAwakening()
                && !boss.isPhaseFourSummoning())
            return fail(source, "Shenron đã ở Phase " + requested + ".");
        ServerLevel level = (ServerLevel) boss.level();
        LivingEntity focus = boss.getTarget();
        LindverEntity linked = boss.getPhaseFourLindver();
        if (linked != null && linked.getTarget() != null) focus = linked.getTarget();
        if (com.bich.shenron.world.altar.AltarEncounter.bound(boss)) {
            var replacement = com.bich.shenron.world.altar.AltarEncounter.replaceForCommand(boss, requested, focus);
            return replacement == null ? fail(source, "No safe position for this phase in the altar.")
                    : success(source, "Shenron entered Phase " + requested + " at the altar.");
        }
        ShenronBossEntity replacement = ModEntities.SHENRON.get().create(level);
        if (replacement == null) return fail(source, "Không thể tạo Shenron cho Phase mới.");
        replacement.moveTo(boss.getX(), boss.getY(), boss.getZ(), boss.getYRot(), 0);
        if (boss.hasCustomName()) replacement.setCustomName(boss.getCustomName());
        if (!level.addFreshEntity(replacement))
            return fail(source, "Không thể thêm Shenron vào thế giới.");
        if (!replacement.configurePhaseForCommand(requested, focus)) {
            replacement.discard();
            return fail(source, "Không thể chuyển Phase (Phase 4 cần chỗ đứng an toàn cho Lindver).");
        }
        // Validate the replacement first. Failure above leaves the original encounter untouched.
        // A fresh combat instance prevents an old skill/awakening controller leaking into the new phase.
        despawnShenron(boss);
        return success(source, "Đã vào thẳng Phase " + requested + " — bỏ qua animation thức tỉnh.");
    }

    private static int shenronSkill(CommandContext<CommandSourceStack> context, Entity explicit) {
        CommandSourceStack source = context.getSource();
        String name = StringArgumentType.getString(context, "name").toLowerCase(Locale.ROOT).replace('-', '_');
        if (name.matches("[0-9]+")) {
            int id;
            try { id = Integer.parseInt(name); }
            catch (NumberFormatException invalid) { return fail(source, "Skill ID must be 1-37."); }
            String[] names = numberedTestSkills();
            name = id > 0 && id <= names.length ? names[id - 1] : "";
            if (name.isEmpty()) return fail(source, id == 4
                    ? "Skill 4 is not implemented in the numbered registry; no skill was cast."
                    : "Skill ID must be 1-37.");
        }
        ShenronBossEntity boss = resolveShenron(source, explicit);
        if (boss == null && explicit != null) return fail(source, "Selected entity is not Shenron.");
        if (boss == null) {
            boss = ModEntities.SHENRON.get().create(source.getLevel());
            if (boss == null) return fail(source, "Cannot create test Shenron.");
            Vec3 at = source.getPosition().add(Vec3.directionFromRotation(0, source.getRotation().y).scale(4));
            boss.moveTo(at.x, at.y, at.z, source.getRotation().y, 0);
            if (!source.getLevel().addFreshEntity(boss)) return fail(source, "Cannot spawn test Shenron.");
        }
        if (!ForceSkillTest.start(source, boss, name)) return 0;
        return success(source, "Started force-test " + name.toUpperCase(Locale.ROOT) + " on " + boss.getUUID());
    }

    private static String[] numberedTestSkills() {
        String[] combat = com.bich.shenron.combat.ShenronPhase5Rules.commandNames();
        String[] tests = java.util.Arrays.copyOf(combat, combat.length + 1);
        tests[combat.length] = "heavenly_punishment";
        return tests;
    }

    private static int phaseFiveSkillList(CommandSourceStack source) {
        String[] names = numberedTestSkills();
        source.sendSuccess(() -> Component.literal("/sv skill <ID> [boss] ? force-test registry"), false);
        for (int i = 0; i < names.length; i++) {
            String row = (i + 1) + ": " + (names[i].isEmpty() ? "UNIMPLEMENTED" : names[i])
                    + " | Phase " + (i < 2 ? "1,2,3,5" : i < 7 ? "2,3,5" : i < 17 ? "3,5" : "5")
                    + " | " + (names[i].isEmpty() ? "unavailable" : "implemented");
            source.sendSuccess(() -> Component.literal(row), false);
        }
        return 1;
    }

    private static int lindverSkill(CommandContext<CommandSourceStack> context, Entity explicit) {
        CommandSourceStack source = context.getSource();
        LindverEntity lindver = resolveLindver(source, explicit);
        if (lindver == null && explicit != null) return fail(source, "Selected entity is not Lindver.");
        if (lindver == null) {
            lindver = ModEntities.LINDVER.get().create(source.getLevel());
            if (lindver == null) return fail(source, "Cannot create Lindver.");
            Vec3 at = source.getPosition().add(4, 0, 0);
            lindver.moveTo(at.x, at.y, at.z, source.getRotation().y, 0);
            LindverCombatController.configureStandalone(lindver);
            if (!source.getLevel().addFreshEntity(lindver)) return fail(source, "Cannot spawn Lindver.");
        }
        int number = IntegerArgumentType.getInteger(context, "number");
        if (!ForceSkillTest.startLindver(source, lindver, number)) return 0;
        return success(source, "Đã ép Lindver dùng Skill " + number + " — "
                + LindverCombatController.skillName(number) + ".");
    }

    private static int cooldownReset(CommandContext<CommandSourceStack> context, Entity explicit) {
        CommandSourceStack source = context.getSource();
        Entity boss = resolveCombatBoss(source, explicit);
        if (boss instanceof LindverEntity lindver) {
            LindverCombatController.resetCooldownsForCommand(lindver);
            return success(source, "Đã reset toàn bộ cooldown Lindver.");
        }
        if (boss instanceof ShenronBossEntity shenron) {
            shenron.resetAllSkillCooldownsForCommand();
            return success(source, "Đã reset toàn bộ cooldown Shenron.");
        }
        return fail(source, "Không tìm thấy boss.");
    }


    private static int aiTarget(CommandContext<CommandSourceStack> context, Entity explicit)
            throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        Entity boss = resolveCombatBoss(source, explicit);
        if (boss instanceof LindverEntity lindver
                && LindverCombatController.setCommandTarget(source.getLevel(), lindver, player))
            return success(source, "Lindver đã khóa mục tiêu " + player.getName().getString() + ".");
        if (boss instanceof ShenronBossEntity shenron) {
            if (shenron.isPhase4() && shenron.getPhaseFourLindver() != null
                    && LindverCombatController.setCommandTarget(source.getLevel(),
                    shenron.getPhaseFourLindver(), player))
                return success(source, "Lindver Phase 4 đã khóa mục tiêu "
                        + player.getName().getString() + ".");
            if (shenron.setCommandTarget(player))
                return success(source, "Shenron đã khóa mục tiêu "
                        + player.getName().getString() + ".");
        }
        return fail(source, "Không thể gán mục tiêu cho boss hiện tại.");
    }

    private static int aiWeights(CommandContext<CommandSourceStack> context, Entity explicit) {
        CommandSourceStack source = context.getSource();
        LindverEntity lindver = resolveLindver(source, explicit);
        if (lindver == null) return fail(source, "Không tìm thấy Lindver.");
        source.sendSuccess(() -> Component.literal("Trọng số Lindver: "
                + LindverCombatController.baseWeightSummary()), false);
        source.sendSuccess(() -> Component.literal(
                "Xác suất thực tế còn thay đổi theo cự ly, mục tiêu, LoS, HP, cooldown và lịch sử chiêu."), false);
        return 1;
    }

    private static int aiAnalyze(CommandContext<CommandSourceStack> context, Entity explicit) {
        CommandSourceStack source = context.getSource();
        LindverEntity lindver = resolveLindver(source, explicit);
        if (lindver == null) return fail(source, "Không tìm thấy Lindver.");
        int seconds = IntegerArgumentType.getInteger(context, "seconds");
        ANALYSES.put(lindver.getUUID(), new AnalysisSession(source, lindver,
                source.getLevel().getGameTime() + seconds * 20L));
        return success(source, "Bắt đầu phân tích AI Lindver trong " + seconds + " giây.");
    }

    private static int rageSet(CommandContext<CommandSourceStack> context, Entity explicit) {
        CommandSourceStack source = context.getSource();
        LindverEntity lindver = resolveLindver(source, explicit);
        if (lindver == null) return fail(source, "Không tìm thấy Lindver.");
        int amount = IntegerArgumentType.getInteger(context, "amount");
        if (!LindverRageSystem.setRageForCommand(lindver, amount))
            return fail(source, "Không thể đặt Rage.");
        return success(source, "Rage Lindver = " + amount + "/100.");
    }

    private static int ultimate(CommandContext<CommandSourceStack> context, Entity explicit) {
        CommandSourceStack source = context.getSource();
        LindverEntity lindver = resolveLindver(source, explicit);
        if (lindver == null) return fail(source, "Không tìm thấy Lindver.");
        if (!ForceSkillTest.startLindver(source, lindver, 14)) return 0;
        return success(source, "Lindver bắt đầu tụ lực Ultimate Laser.");
    }

    private static int debugHitbox(CommandContext<CommandSourceStack> context, boolean enabled) {
        CommandSourceStack source = context.getSource();
        Entity entity = source.getEntity();
        if (!(entity instanceof ServerPlayer player))
            return fail(source, "Lệnh hitbox cần được dùng bởi người chơi.");
        player.getPersistentData().putBoolean(DEBUG_HITBOX_TAG, enabled);
        return success(source, "Debug hitbox: " + (enabled ? "ON" : "OFF") + ".");
    }

    private static int testAllSkills(CommandContext<CommandSourceStack> context, Entity explicit) {
        CommandSourceStack source = context.getSource();
        LindverEntity lindver = resolveLindver(source, explicit);
        if (lindver == null) return fail(source, "Không tìm thấy Lindver.");
        if (resolveLindverTarget(source.getLevel(), lindver) == null)
            return fail(source, "Hãy dùng /sv ai target <player> trước khi test.");
        SKILL_TESTS.put(lindver.getUUID(),
                new SkillTestSession(source, source.getLevel().getGameTime()));
        return success(source, "Bắt đầu kiểm thử tuần tự Skill 1–13; skill thiếu điều kiện sẽ được báo bỏ qua.");
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof LindverEntity lindver
                && lindver.level() instanceof ServerLevel level && lindver.isAlive()) {
            tickAnalysis(level, lindver);
            tickSkillTest(level, lindver);
        }
        if (event.getEntity() instanceof ServerPlayer player
                && player.level() instanceof ServerLevel level
                && player.getPersistentData().getBoolean(DEBUG_HITBOX_TAG)
                && (player.tickCount % 5) == 0) {
            drawDebugHitbox(level, player);
        }
    }

    private static void tickAnalysis(ServerLevel level, LindverEntity lindver) {
        AnalysisSession session = ANALYSES.get(lindver.getUUID());
        if (session == null) return;
        long counter = LindverCombatController.getAttackChoiceCounter(lindver);
        if (counter > session.observedCounter) {
            int id = LindverCombatController.getLastAttackChoiceId(lindver);
            int index = id < 0 ? 0 : Math.min(14, id);
            session.counts[index] += (int) Math.min(Integer.MAX_VALUE,
                    counter - session.observedCounter);
            session.observedCounter = counter;
        }
        if (level.getGameTime() < session.endTime) return;
        ANALYSES.remove(lindver.getUUID());
        int total = 0;
        for (int count : session.counts) total += count;
        StringBuilder report = new StringBuilder("AI Lindver: total=").append(total);
        for (int i = 0; i < session.counts.length; i++) {
            if (session.counts[i] == 0) continue;
            String name = i == 0 ? "MELEE" : i == 14 ? "ULTIMATE"
                    : i + "-" + LindverCombatController.skillName(i);
            double percent = total == 0 ? 0.0D : session.counts[i] * 100.0D / total;
            report.append(" | ").append(name).append('=').append(session.counts[i])
                    .append(String.format(Locale.ROOT, " (%.1f%%)", percent));
        }
        session.source.sendSuccess(() -> Component.literal(report.toString()), false);
    }

    private static void tickSkillTest(ServerLevel level, LindverEntity lindver) {
        SkillTestSession session = SKILL_TESTS.get(lindver.getUUID());
        if (session == null || level.getGameTime() < session.nextAttemptTime
                || ForceSkillTest.active(lindver)
                || LindverCombatController.getCurrentSkillId(lindver) != 0) return;
        if (session.nextSkill > 14) {
            SKILL_TESTS.remove(lindver.getUUID());
            session.source.sendSuccess(() -> Component.literal(
                    "Đã hoàn tất test Skill 1–13; bỏ qua " + session.skipped
                            + " skill vì điều kiện thực chiến chưa đạt."), false);
            return;
        }
        int skill = session.nextSkill++;
        boolean started = ForceSkillTest.startLindver(session.source, lindver, skill);
        if (!started) session.skipped++;
        session.source.sendSuccess(() -> Component.literal("Test Skill " + skill + " — "
                + LindverCombatController.skillName(skill) + (started ? ": STARTED" : ": FAILED (see server log)")), false);
        session.nextAttemptTime = level.getGameTime() + 20L;
    }

    private static void drawDebugHitbox(ServerLevel level, ServerPlayer player) {
        Entity boss = resolveCombatBoss(player.createCommandSourceStack(), null);
        if (boss == null) return;
        AABB box = boss.getBoundingBox();
        LivingEntity target = boss instanceof ShenronBossEntity shenron ? shenron.getTarget()
                : boss instanceof LindverEntity lindver ? lindver.getTarget() : null;
        if (target != null) box = target.getBoundingBox().inflate(0.35D);
        double[] xs = {box.minX, box.maxX};
        double[] ys = {box.minY, box.maxY};
        double[] zs = {box.minZ, box.maxZ};
        for (double x : xs) for (double y : ys) for (double z : zs)
            level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
    }

    private static LivingEntity resolveLindverTarget(ServerLevel level, LindverEntity lindver) {
        if (lindver.getTarget() != null && lindver.getTarget().isAlive()) return lindver.getTarget();
        ServerPlayer nearest = level.players().stream()
                .filter(player -> player.isAlive() && !player.isCreative() && !player.isSpectator())
                .min(Comparator.comparingDouble(player -> player.distanceToSqr(lindver)))
                .orElse(null);
        if (nearest != null) LindverCombatController.setCommandTarget(level, lindver, nearest);
        return nearest;
    }

    private static ShenronBossEntity replaceWithPhaseOne(ShenronBossEntity oldBoss) {
        if (!(oldBoss.level() instanceof ServerLevel level)) return null;
        if (com.bich.shenron.world.altar.AltarEncounter.bound(oldBoss))
            return com.bich.shenron.world.altar.AltarEncounter.replaceForCommand(oldBoss, 1, oldBoss.getTarget());
        Vec3 position = oldBoss.position();
        float yaw = oldBoss.getYRot();
        LivingEntity target = oldBoss.getTarget();
        despawnShenron(oldBoss);
        ShenronBossEntity replacement = ModEntities.SHENRON.get().create(level);
        if (replacement == null) return null;
        replacement.moveTo(position.x, position.y, position.z, yaw, 0.0F);
        if (!level.addFreshEntity(replacement)) return null;
        if (target != null && target.isAlive()) replacement.setCommandTarget(target);
        return replacement;
    }

    private static void despawnShenron(ShenronBossEntity boss) {
        if (!(boss.level() instanceof ServerLevel level) || boss.isRemoved()) return;
        LindverEntity linked = boss.getPhaseFourLindver();
        if (linked != null) LindverCombatController.despawnForCommand(linked);
        for (ShenronBossEntity clone : level.getEntitiesOfClass(ShenronBossEntity.class,
                boss.getBoundingBox().inflate(256.0D), entity -> entity.isShadowClone()
                        && boss.getUUID().equals(entity.getShadowOwnerUUID()))) clone.discard();
        ShenronPhase3SkillSystem.clearForBoss(boss);
        boss.discard();
    }

    private static Entity resolveCombatBoss(CommandSourceStack source, Entity explicit) {
        if (explicit instanceof ShenronBossEntity shenron && !shenron.isShadowClone()) return shenron;
        if (explicit instanceof LindverEntity lindver) return lindver;
        if (explicit != null) return null;
        ShenronBossEntity shenron = nearestShenron(source);
        LindverEntity lindver = nearestLindver(source);
        if (shenron == null) return lindver;
        if (lindver == null) return shenron;
        Vec3 at = source.getPosition();
        return shenron.distanceToSqr(at) <= lindver.distanceToSqr(at) ? shenron : lindver;
    }

    private static ShenronBossEntity resolveShenron(CommandSourceStack source, Entity explicit) {
        if (explicit instanceof ShenronBossEntity boss && !boss.isShadowClone()) return boss;
        if (explicit instanceof LindverEntity lindver) return ShenronPhase4Controller.findOwner(lindver);
        return explicit == null ? nearestShenron(source) : null;
    }

    private static LindverEntity resolveLindver(CommandSourceStack source, Entity explicit) {
        if (explicit instanceof LindverEntity lindver) return lindver;
        if (explicit instanceof ShenronBossEntity boss) return boss.getPhaseFourLindver();
        return explicit == null ? nearestLindver(source) : null;
    }

    private static ShenronBossEntity nearestShenron(CommandSourceStack source) {
        Vec3 at = source.getPosition();
        AABB area = searchArea(at);
        return source.getLevel().getEntitiesOfClass(ShenronBossEntity.class, area,
                boss -> boss.isAlive() && !boss.isShadowClone()).stream()
                .min(Comparator.comparingDouble(boss -> boss.distanceToSqr(at))).orElse(null);
    }

    private static LindverEntity nearestLindver(CommandSourceStack source) {
        Vec3 at = source.getPosition();
        return source.getLevel().getEntitiesOfClass(LindverEntity.class, searchArea(at),
                Entity::isAlive).stream()
                .min(Comparator.comparingDouble(boss -> boss.distanceToSqr(at))).orElse(null);
    }

    private static AABB searchArea(Vec3 center) {
        return new AABB(center.x - SEARCH_RANGE, center.y - SEARCH_RANGE,
                center.z - SEARCH_RANGE, center.x + SEARCH_RANGE,
                center.y + SEARCH_RANGE, center.z + SEARCH_RANGE);
    }

    private static int success(CommandSourceStack source, String message) {
        source.sendSuccess(() -> Component.literal(message), true);
        return 1;
    }

    private static int fail(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal(message));
        return 0;
    }
}
