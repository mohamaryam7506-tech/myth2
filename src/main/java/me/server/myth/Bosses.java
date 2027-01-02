package me.server.myth;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

// البوصات الثلاثة
class Bosses {
    static final String[] NAMES = {"demon", "dragon", "spider"};
    private static final String[] TITLES = {"Abyss Demon", "Hell Dragon", "Cursed Crawler"};
    private static final double[] HEALTH = {1000, 1024, 800};
    private static final double[] SCALE = {2.3, 2.5, 1.5};

    private static final class Boss {
        Mob mob;
        int type, move;
        ServerBossEvent bar;
        boolean enraged;
        long nextSpecial;
        LivingEntity held;
        Vec3 heldAt;
        long heldUntil;
        final List<Mob> minions = new ArrayList<>();
    }

    private final Swords swords;
    private final List<Boss> bosses = new ArrayList<>();
    private final List<Entity> stale = new ArrayList<>();
    private long now;

    Bosses(Swords swords) {
        this.swords = swords;
    }

    void register() {
        // بوص بقى من قبل (بعد إغلاق العالم) يتمسح
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.getTags().contains("myth_boss")) stale.add(entity);
        });
    }

    int indexOf(Entity entity) {
        for (Boss b : bosses) if (b.mob == entity) return b.type;
        return -1;
    }

    boolean summon(ServerPlayer p, int type) {
        if (bosses.size() >= 3) {
            p.displayClientMessage(Component.literal("Too many bosses alive"), true);
            return false;
        }
        Mob mob = swords.spawn(p, EntityType.IRON_GOLEM, HEALTH[type], SCALE[type]);
        if (mob == null) return false;
        Vec3 ahead = p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(8));
        mob.setPos(ahead.x, p.getY() + 0.5, ahead.z);
        mob.addTag("myth_boss");
        mob.setPersistenceRequired();
        set(mob, Attributes.ARMOR, 20);
        set(mob, Attributes.ARMOR_TOUGHNESS, 12);
        set(mob, Attributes.KNOCKBACK_RESISTANCE, 1);
        set(mob, Attributes.MOVEMENT_SPEED, 0.32);
        set(mob, Attributes.ATTACK_DAMAGE, 22);
        set(mob, Attributes.FOLLOW_RANGE, 64);
        swords.skin(mob, NAMES[type]);

        Boss boss = new Boss();
        boss.mob = mob;
        boss.type = type;
        boss.nextSpecial = now + 80;
        boss.bar = new ServerBossEvent(Component.literal(TITLES[type]), type == 0 ? BossEvent.BossBarColor.RED
                : type == 1 ? BossEvent.BossBarColor.YELLOW : BossEvent.BossBarColor.GREEN,
                BossEvent.BossBarOverlay.NOTCHED_10);
        bosses.add(boss);

        ServerLevel level = p.level();
        cloud(level, ParticleTypes.LARGE_SMOKE, mob.position().add(0, 2, 0), 400, 2.5);
        cloud(level, ParticleTypes.SQUID_INK, mob.position().add(0, 1, 0), 300, 2.0);
        return true;
    }

    private static void set(Mob mob, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> type, double value) {
        var attribute = mob.getAttribute(type);
        if (attribute != null) attribute.setBaseValue(value);
    }

    private static void cloud(ServerLevel level, ParticleOptions type, Vec3 at, int count, double spread) {
        level.sendParticles(type, at.x, at.y, at.z, count, spread, spread, spread, 0.03);
    }

    private static void noise(ServerLevel level, Vec3 at, net.minecraft.sounds.SoundEvent sound, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.HOSTILE, 1.5f, pitch);
    }

    void tick(long ticks) {
        now = ticks;
        stale.forEach(Entity::discard);
        stale.clear();
        bosses.removeIf(b -> {
            if (b.mob.isAlive() && !b.mob.isRemoved()) {
                update(b);
                return false;
            }
            b.bar.removeAllPlayers();
            b.minions.forEach(Entity::discard);
            return true;
        });
    }

    void clear() {
        for (Boss b : bosses) {
            b.bar.removeAllPlayers();
            b.minions.forEach(Entity::discard);
            b.mob.discard();
        }
        bosses.clear();
    }

    private void update(Boss b) {
        Mob mob = b.mob;
        ServerLevel level = (ServerLevel) mob.level();
        mob.clearFire();
        b.bar.setProgress(mob.getHealth() / mob.getMaxHealth());
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(mob) < 60 * 60) b.bar.addPlayer(viewer);
            else b.bar.removePlayer(viewer);
        }

        LivingEntity target = null;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || !player.isAlive() || player.distanceToSqr(mob) > 48 * 48) continue;
            if (target == null || player.distanceToSqr(mob) < target.distanceToSqr(mob)) target = player;
        }

        // المرحلة الثانية: غضب
        if (!b.enraged && mob.getHealth() < mob.getMaxHealth() / 2) {
            b.enraged = true;
            mob.heal(mob.getMaxHealth() * 0.1f);
            set(mob, Attributes.MOVEMENT_SPEED, 0.4);
            cloud(level, ParticleTypes.EXPLOSION, mob.position().add(0, 3, 0), 12, 2.0);
            noise(level, mob.position(), SoundEvents.WARDEN_EMERGE, 0.5f);
        }
        if (b.enraged && now % 4 == 0) cloud(level, ParticleTypes.SOUL_FIRE_FLAME, mob.position().add(0, 2, 0), 8, 1.2);

        // العالق في الشبكة
        if (b.held != null) {
            if (now > b.heldUntil || !b.held.isAlive() || b.held.level() != level) {
                b.held = null;
            } else {
                b.held.teleportTo(b.heldAt.x, b.heldAt.y, b.heldAt.z);
                cloud(level, ParticleTypes.WHITE_ASH, b.heldAt.add(0, 1, 0), 20, 0.5);
            }
        }

        b.minions.removeIf(m -> !m.isAlive());
        for (Mob minion : b.minions) {
            if (target == null) continue;
            minion.setTarget(target);
            if (now % 10 == 0) minion.getNavigation().moveTo(target, 1.3);
        }

        if (target == null) return;
        mob.setTarget(target);
        if (now % 10 == 0) mob.getNavigation().moveTo(target, 1.2);

        double distance = mob.distanceTo(target);
        double reach = mob.getBbWidth() / 2 + 3;
        if (now % (b.enraged ? 20 : 30) == 0 && distance < reach) { // الضربة العادية
            swords.pose(mob, "attack", 500L);
            hit(level, mob, target, b.enraged ? 22f : 16f);
        }

        if (now >= b.nextSpecial) {
            b.nextSpecial = now + (b.enraged ? 70 : 120);
            swords.pose(mob, "attack", 900L);
            int move = b.move++ % 4;
            if (b.type == 0) demon(b, level, target, move);
            else if (b.type == 1) dragon(b, level, target, move);
            else spider(b, level, target, move);
        }
    }

    private static void hit(ServerLevel level, Mob from, LivingEntity to, float damage) {
        to.hurtServer(level, level.damageSources().mobAttack(from), damage);
    }

    private List<LivingEntity> around(Boss b, ServerLevel level, double radius) {
        return level.getEntitiesOfClass(LivingEntity.class, b.mob.getBoundingBox().inflate(radius),
                e -> e != b.mob && e.isAlive() && !b.minions.contains(e) && !e.getTags().contains("myth_boss"));
    }

    private static void launch(LivingEntity e, Vec3 from, double power, double up) {
        Vec3 away = e.position().subtract(from).multiply(1, 0, 1).normalize().scale(power);
        e.setDeltaMovement(away.x, up, away.z);
        e.hurtMarked = true;
    }

    private static void ring(ServerLevel level, ParticleOptions type, Vec3 c, double radius) {
        for (int i = 0; i < 48; i++) {
            double a = i * Math.PI / 24;
            cloud(level, type, c.add(Math.cos(a) * radius, 0.2, Math.sin(a) * radius), 3, 0.2);
        }
    }

    private void minions(Boss b, ServerPlayer near, EntityType<?> type, int count, double health, double scale, String skin) {
        for (int i = 0; i < count && b.minions.size() < 4; i++) {
            Mob minion = swords.spawn(near, type, health, scale);
            if (minion == null) continue;
            minion.setPos(b.mob.getX() + (i % 2 == 0 ? 3 : -3), b.mob.getY() + 0.5, b.mob.getZ() + i);
            if (skin != null) swords.skin(minion, skin);
            b.minions.add(minion);
        }
    }

    // ---------------- Abyss Demon ----------------
    private void demon(Boss b, ServerLevel level, LivingEntity target, int move) {
        Mob mob = b.mob;
        if (move == 0) { // ضربة الأرض
            noise(level, mob.position(), SoundEvents.WARDEN_EMERGE, 0.8f);
            for (double r = 3; r <= 9; r += 3) ring(level, ParticleTypes.LARGE_SMOKE, mob.position(), r);
            for (LivingEntity e : around(b, level, 9)) {
                hit(level, mob, e, 14f);
                launch(e, mob.position(), 0.8, 1.0);
            }
        } else if (move == 1) { // يظهر وراك
            cloud(level, ParticleTypes.SQUID_INK, mob.position().add(0, 3, 0), 150, 1.5);
            Vec3 behind = target.position().subtract(target.getLookAngle().multiply(1, 0, 1).normalize().scale(3));
            mob.teleportTo(behind.x, target.getY(), behind.z);
            cloud(level, ParticleTypes.SQUID_INK, mob.position().add(0, 3, 0), 150, 1.5);
            hit(level, mob, target, 18f);
        } else if (move == 2) { // يجبدك
            noise(level, mob.position(), SoundEvents.WARDEN_SONIC_CHARGE, 0.7f);
            for (LivingEntity e : around(b, level, 18)) {
                Vec3 pull = mob.position().subtract(e.position()).normalize().scale(1.4);
                e.setDeltaMovement(pull.x, 0.4, pull.z);
                e.hurtMarked = true;
                e.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100, 0));
            }
        } else if (target instanceof ServerPlayer player) { // جنود الهاوية
            minions(b, player, EntityType.WITHER_SKELETON, 2, 60, 1.4, "warrior");
        }
    }

    // ---------------- Hell Dragon ----------------
    private void dragon(Boss b, ServerLevel level, LivingEntity target, int move) {
        Mob mob = b.mob;
        Vec3 mouth = mob.position().add(0, mob.getBbHeight() * 0.9, 0);
        Vec3 way = target.position().add(0, 1, 0).subtract(mouth).normalize();
        if (move == 0) { // نفس النار
            noise(level, mob.position(), SoundEvents.BLAZE_SHOOT, 0.5f);
            for (int i = 2; i < 18; i++) cloud(level, ParticleTypes.FLAME, mouth.add(way.scale(i)), 14, i * 0.07);
            for (LivingEntity e : around(b, level, 18)) {
                Vec3 to = e.position().add(0, 1, 0).subtract(mouth);
                if (to.normalize().dot(way) > 0.88 && to.length() < 18) {
                    hit(level, mob, e, 16f);
                    e.setRemainingFireTicks(120);
                }
            }
        } else if (move == 1) { // يطير وينقض
            Vec3 jump = target.position().subtract(mob.position()).multiply(0.11, 0, 0.11);
            mob.setDeltaMovement(jump.x, 1.3, jump.z);
            mob.hurtMarked = true;
            b.nextSpecial = now + 30; // الضربة الجاية سريعة: جناح
        } else if (move == 2) { // ريح الجناحين
            noise(level, mob.position(), SoundEvents.WARDEN_EMERGE, 1.4f);
            ring(level, ParticleTypes.EXPLOSION, mob.position(), 5);
            for (LivingEntity e : around(b, level, 11)) {
                hit(level, mob, e, 10f);
                launch(e, mob.position(), 2.0, 0.6);
            }
        } else { // مطر النار
            for (int i = 0; i < 10; i++) {
                Entity ball = EntityType.SMALL_FIREBALL.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
                if (ball == null) continue;
                ball.setPos(target.getX() + level.getRandom().nextDouble() * 10 - 5, target.getY() + 12 + i,
                        target.getZ() + level.getRandom().nextDouble() * 10 - 5);
                ball.setDeltaMovement(0, -0.8, 0);
                level.addFreshEntity(ball);
            }
        }
    }

    // ---------------- Cursed Crawler ----------------
    private void spider(Boss b, ServerLevel level, LivingEntity target, int move) {
        Mob mob = b.mob;
        if (move == 0) { // شبكة تشدك
            b.held = target;
            b.heldAt = target.position();
            b.heldUntil = now + 50;
            noise(level, target.position(), SoundEvents.WARDEN_SONIC_CHARGE, 1.6f);
        } else if (move == 1) { // سحابة السم
            cloud(level, ParticleTypes.ITEM_SLIME, mob.position().add(0, 1, 0), 300, 3.5);
            for (LivingEntity e : around(b, level, 8)) {
                hit(level, mob, e, 8f);
                e.addEffect(new MobEffectInstance(MobEffects.POISON, 140, 1));
            }
        } else if (move == 2) { // نقزة
            Vec3 jump = target.position().subtract(mob.position()).multiply(0.13, 0, 0.13);
            mob.setDeltaMovement(jump.x, 0.9, jump.z);
            mob.hurtMarked = true;
        } else if (target instanceof ServerPlayer player) { // أولادها
            minions(b, player, EntityType.CAVE_SPIDER, 3, 30, 1.6, null);
        }
    }
}
