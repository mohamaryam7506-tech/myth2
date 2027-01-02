package me.server.myth;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// الجنود، الشخصيات، القلعة والمعسكر
class Kingdom {
    static final String[] SOLDIERS = {"swordsman", "archer", "tank"};
    static final String[] NPCS = {"captain", "merchant", "sage"};
    private static final String[] LOOKS = {"soldier_sword", "soldier_archer", "soldier_tank"};
    private static final int[] PRICE = {5, 8, 12};
    private static final double[] HEALTH = {40, 30, 90};
    private static final int MAX_SOLDIERS = 6;

    // عدد الجنود من كل نوع: آحاد، عشرات، مئات
    private static final AttachmentType<Integer> ARMY = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath("myth", "army"), b -> b.persistent(Codec.INT).copyOnDeath());

    private static final class Soldier {
        Mob mob;
        int type;
        boolean stay;
    }

    private final Swords swords;
    private final Map<UUID, List<Soldier>> armies = new HashMap<>();
    private final Map<UUID, Integer> offer = new HashMap<>();
    private final List<Entity> loaded = new ArrayList<>();
    private Item manaEye, guideBook;
    private Item[] sigils;
    private int nextSigil;
    private long now;

    Kingdom(Swords swords) {
        this.swords = swords;
    }

    void register(Item manaEye, Item guideBook, Item[] sigils) {
        this.manaEye = manaEye;
        this.guideBook = guideBook;
        this.sigils = sigils;

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.getTags().contains("myth_soldier") || entity.getTags().contains("myth_skin")
                    || entity.getTags().stream().anyMatch(t -> t.startsWith("myth_look_"))) loaded.add(entity);
        });

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer p) || !(entity instanceof Mob mob)) {
                return InteractionResult.PASS;
            }
            for (String name : NPCS) {
                if (mob.getTags().contains("myth_look_npc_" + name)) {
                    talk(p, name);
                    return InteractionResult.SUCCESS;
                }
            }
            for (Soldier s : army(p)) {
                if (s.mob != mob) continue;
                s.stay = !s.stay;
                mob.setNoAi(s.stay);
                say(p, s.stay ? "Soldier: I will hold this position" : "Soldier: I follow you");
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        // ما تأذيش جنودك وهوما ما يأذوكش
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            Entity from = source.getEntity();
            if (entity instanceof ServerPlayer p && army(p).stream().anyMatch(s -> s.mob == from)) return false;
            return !(from instanceof ServerPlayer p && army(p).stream().anyMatch(s -> s.mob == entity));
        });
    }

    private static void say(ServerPlayer p, String text) {
        p.displayClientMessage(Component.literal(text), false);
    }

    private List<Soldier> army(ServerPlayer p) {
        return armies.getOrDefault(p.getUUID(), List.of());
    }

    private static int count(ServerPlayer p, int type) {
        return p.getAttachedOrElse(ARMY, 0) / (int) Math.pow(10, type) % 10;
    }

    private static void change(ServerPlayer p, int type, int by) {
        p.setAttached(ARMY, Math.max(0, p.getAttachedOrElse(ARMY, 0) + by * (int) Math.pow(10, type)));
    }

    // ---------------- soldiers ----------------

    boolean hire(ServerPlayer p, int type) {
        if (count(p, 0) + count(p, 1) + count(p, 2) >= MAX_SOLDIERS) {
            say(p, "Your army is full (" + MAX_SOLDIERS + ")");
            return false;
        }
        change(p, type, 1);
        recruit(p, type);
        return true;
    }

    private void recruit(ServerPlayer p, int type) {
        Mob mob = swords.spawn(p, EntityType.IRON_GOLEM, HEALTH[type], type == 2 ? 0.85 : 0.72);
        if (mob == null) return;
        mob.addTag("myth_soldier");
        mob.setPersistenceRequired();
        swords.quietSkin(mob, LOOKS[type]);
        Soldier s = new Soldier();
        s.mob = mob;
        s.type = type;
        armies.computeIfAbsent(p.getUUID(), k -> new ArrayList<>()).add(s);
    }

    void tick(MinecraftServer server, long ticks) {
        now = ticks;
        reload();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.isAlive()) continue;
            if (!armies.containsKey(p.getUUID())) { // دخل للعالم: يرجعو جنوده
                armies.put(p.getUUID(), new ArrayList<>());
                for (int type = 0; type < 3; type++) {
                    for (int i = 0; i < count(p, type); i++) recruit(p, type);
                }
            }
            command(p);
        }
    }

    private void command(ServerPlayer p) {
        ServerLevel level = p.level();
        List<Soldier> lost = new ArrayList<>();
        for (Soldier s : new ArrayList<>(army(p))) {
            Mob mob = s.mob;
            if (mob.getHealth() <= 0) { // مات
                change(p, s.type, -1);
                army(p).remove(s);
                say(p, "A soldier has fallen");
                continue;
            }
            if (mob.isRemoved() || mob.level() != level) { // بقى بعيد: نعاودو نجيبوه
                lost.add(s);
                continue;
            }
            mob.clearFire();
            if (!s.stay && mob.distanceToSqr(p) > 24 * 24) mob.teleportTo(p.getX(), p.getY(), p.getZ());

            LivingEntity target = null;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(14),
                    e -> e.isAlive() && (e instanceof Enemy || e.getTags().contains("myth_boss")))) {
                if (swords.isMinionOf(p, e)) continue;
                if (target == null || e.distanceToSqr(mob) < target.distanceToSqr(mob)) target = e;
            }
            mob.setTarget(target);
            if (target == null) {
                if (!s.stay && now % 10 == 0 && mob.distanceToSqr(p) > 16) mob.getNavigation().moveTo(p, 1.2);
                continue;
            }
            if (s.type == 1) { // الرامي: يضرب من بعيد
                if (!s.stay && now % 10 == 0 && mob.distanceTo(target) > 12) mob.getNavigation().moveTo(target, 1.1);
                if (now % 30 == 0 && mob.hasLineOfSight(target)) {
                    swords.pose(mob, "attack", 500L);
                    Vec3 from = mob.position().add(0, 1.5, 0);
                    Vec3 line = target.position().add(0, target.getBbHeight() / 2, 0).subtract(from);
                    for (int i = 1; i < 16; i++) {
                        Vec3 at = from.add(line.scale(i / 16.0));
                        level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 1, 0, 0, 0, 0);
                    }
                    target.hurtServer(level, level.damageSources().mobAttack(mob), 6f);
                }
                continue;
            }
            if (!s.stay && now % 10 == 0) mob.getNavigation().moveTo(target, 1.3);
            double reach = mob.getBbWidth() / 2 + target.getBbWidth() / 2 + 1.5;
            if (now % 20 == 0 && mob.distanceToSqr(target) < reach * reach) {
                swords.pose(mob, "attack", 400L);
                target.hurtServer(level, level.damageSources().mobAttack(mob), s.type == 2 ? 5f : 9f);
            }
        }
        for (Soldier s : lost) {
            army(p).remove(s);
            s.mob.discard();
            recruit(p, s.type);
        }
    }

    // الأشكال ترجع بعد إعادة فتح العالم
    private void reload() {
        if (loaded.isEmpty()) return;
        List<Entity> batch = new ArrayList<>(loaded);
        loaded.clear();
        for (Entity e : batch) {
            if (e.isRemoved()) continue;
            if (e.getTags().contains("myth_skin")) {
                if (!swords.isSkinDisplay(e)) e.discard();
            } else if (e.getTags().contains("myth_soldier")) {
                boolean mine = armies.values().stream().anyMatch(a -> a.stream().anyMatch(s -> s.mob == e));
                if (!mine) e.discard();
            } else if (e instanceof Mob mob) {
                for (String tag : e.getTags()) {
                    if (tag.startsWith("myth_look_")) {
                        swords.quietSkin(mob, tag.substring("myth_look_".length()));
                        break;
                    }
                }
            }
        }
    }

    void leave(ServerPlayer p) {
        army(p).forEach(s -> s.mob.discard());
        armies.remove(p.getUUID());
    }

    void clear() {
        armies.values().forEach(a -> a.forEach(s -> s.mob.discard()));
        armies.clear();
    }

    // ---------------- NPC ----------------

    void npc(ServerPlayer p, String name, BlockPos at) {
        Mob mob = swords.spawn(p, EntityType.IRON_GOLEM, 100, 0.72);
        if (mob == null) return;
        mob.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        mob.addTag("myth_look_npc_" + name);
        mob.setNoAi(true);
        mob.setInvulnerable(true);
        mob.setPersistenceRequired();
        mob.setYRot(p.getYRot() + 180);
        mob.yBodyRot = p.getYRot() + 180;
        swords.quietSkin(mob, "npc_" + name);
    }

    private static boolean take(ServerPlayer p, Item item, int amount) {
        ItemStack held = p.getMainHandItem();
        if (!held.is(item) || held.getCount() < amount) return false;
        if (!p.isCreative()) held.shrink(amount);
        return true;
    }

    private void talk(ServerPlayer p, String name) {
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.VILLAGER_AMBIENT,
                net.minecraft.sounds.SoundSource.NEUTRAL, 1f, 1f);
        if (name.equals("captain")) {
            int type = offer.getOrDefault(p.getUUID(), 0);
            if (p.isShiftKeyDown()) {
                type = (type + 1) % 3;
                offer.put(p.getUUID(), type);
            }
            if (!p.isShiftKeyDown() && take(p, Items.EMERALD, PRICE[type])) {
                if (hire(p, type)) say(p, "Captain: Your " + SOLDIERS[type] + " is ready!");
                else if (!p.isCreative()) p.getInventory().add(new ItemStack(Items.EMERALD, PRICE[type]));
            } else {
                say(p, "Captain: A " + SOLDIERS[type] + " costs " + PRICE[type]
                        + " emeralds. Click with emeralds to hire, sneak-click to change.");
            }
        } else if (name.equals("merchant")) {
            if (take(p, manaEye, 8)) {
                p.getInventory().add(new ItemStack(sigils[nextSigil++ % sigils.length]));
                say(p, "Merchant: A boss sigil. Use it wisely...");
            } else if (take(p, Items.EMERALD, 3)) {
                p.getInventory().add(new ItemStack(manaEye));
                say(p, "Merchant: One Mana Eye for you.");
            } else {
                say(p, "Merchant: 3 emeralds = 1 Mana Eye. 8 Mana Eyes = 1 boss sigil.");
            }
        } else {
            p.setAttached(MythMod.MANA, Math.max(MythMod.mana(p), 100));
            if (!p.getInventory().contains(new ItemStack(guideBook))) p.getInventory().add(new ItemStack(guideBook));
            say(p, "Sage: Your mana is restored. The three bosses hold hearts of great power.");
        }
    }

    // ---------------- structures ----------------

    // إحداثيات محلية: x يمين اللاعب، z لقدام
    private record Site(ServerLevel level, BlockPos center, Direction forward) {
        BlockPos at(int x, int y, int z) {
            return center.relative(forward.getClockWise(), x).relative(forward, z).above(y);
        }

        void set(int x, int y, int z, Block block) {
            level.setBlock(at(x, y, z), block.defaultBlockState(), 3);
        }

        void fill(int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
            for (int x = x1; x <= x2; x++)
                for (int y = y1; y <= y2; y++)
                    for (int z = z1; z <= z2; z++) set(x, y, z, block);
        }

        void walls(int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
            for (int x = x1; x <= x2; x++)
                for (int y = y1; y <= y2; y++)
                    for (int z = z1; z <= z2; z++)
                        if (x == x1 || x == x2 || z == z1 || z == z2) set(x, y, z, block);
        }

        void chest(int x, int y, int z, ItemStack... loot) {
            set(x, y, z, Blocks.CHEST);
            if (level.getBlockEntity(at(x, y, z)) instanceof ChestBlockEntity chest) {
                for (int i = 0; i < loot.length; i++) chest.setItem(i * 2 + 1, loot[i]);
            }
        }
    }

    private void guard(ServerPlayer p, Site site, int x, int y, int z) {
        Mob mob = swords.spawn(p, EntityType.WITHER_SKELETON, 50, 1.2);
        if (mob == null) return;
        BlockPos at = site.at(x, y, z);
        mob.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        mob.addTag("myth_look_warrior");
        mob.setPersistenceRequired();
        swords.quietSkin(mob, "warrior");
    }

    void fortress(ServerPlayer p) {
        Direction forward = p.getDirection();
        Site s = new Site(p.level(), p.blockPosition().relative(forward, 20), forward);

        // الساحة والأسوار
        s.fill(-12, 0, -12, 12, 11, 12, Blocks.AIR);
        s.fill(-12, -1, -12, 12, -1, 12, Blocks.DEEPSLATE_TILES);
        s.walls(-12, 0, -12, 12, 5, 12, Blocks.STONE_BRICKS);
        for (int i = -12; i <= 12; i += 2) {
            s.set(i, 6, -12, Blocks.STONE_BRICKS);
            s.set(i, 6, 12, Blocks.STONE_BRICKS);
            s.set(-12, 6, i, Blocks.STONE_BRICKS);
            s.set(12, 6, i, Blocks.STONE_BRICKS);
        }
        s.fill(-2, 0, -12, 2, 4, -12, Blocks.AIR); // الباب
        for (int x : new int[]{-12, 10}) {
            for (int z : new int[]{-12, 10}) {
                s.walls(x, 0, z, x + 2, 9, z + 2, Blocks.POLISHED_BLACKSTONE_BRICKS);
                s.set(x + 1, 10, z + 1, Blocks.SOUL_LANTERN);
                s.fill(x, 9, z, x + 2, 9, z + 2, Blocks.POLISHED_BLACKSTONE_BRICKS);
            }
        }
        // البرج الرئيسي
        s.walls(-5, 0, 1, 5, 6, 9, Blocks.DEEPSLATE_BRICKS);
        s.fill(-5, 7, 1, 5, 7, 9, Blocks.DEEPSLATE_TILES);
        s.fill(-1, 0, 1, 1, 3, 1, Blocks.AIR);
        s.set(-4, 0, 8, Blocks.SOUL_LANTERN);
        s.set(4, 0, 8, Blocks.SOUL_LANTERN);
        s.chest(0, 0, 8, new ItemStack(Items.EMERALD, 24), new ItemStack(manaEye, 6), new ItemStack(Items.GOLDEN_APPLE, 3));

        // الدنجن تحت الأرض
        s.fill(-9, -9, -8, 9, -2, 10, Blocks.DEEPSLATE_BRICKS);
        s.fill(-8, -8, -7, 8, -3, 9, Blocks.AIR);
        for (int x : new int[]{-5, 5}) {
            for (int z : new int[]{-3, 5}) {
                s.fill(x, -8, z, x, -3, z, Blocks.POLISHED_BLACKSTONE_BRICKS);
                s.set(x > 0 ? x - 1 : x + 1, -8, z, Blocks.SOUL_LANTERN);
            }
        }
        for (int i = 1; i <= 7; i++) { // الدرج
            s.fill(-8, -i, -12 + i, -7, 3 - i, -12 + i, Blocks.AIR);
            s.fill(-8, -1 - i, -12 + i, -7, -1 - i, -12 + i, Blocks.DEEPSLATE_BRICKS);
        }
        s.chest(0, -8, 8, new ItemStack(sigils[p.getRandom().nextInt(sigils.length)]),
                new ItemStack(manaEye, 10), new ItemStack(Items.DIAMOND, 6), new ItemStack(Items.EMERALD, 16));

        for (int x : new int[]{-7, 7}) guard(p, s, x, 0, -6);
        for (int x : new int[]{-4, 0, 4}) guard(p, s, x, -8, 5);
    }

    private void tent(Site s, int x, int z) {
        for (int i = 0; i < 3; i++) {
            s.fill(x - 2 + i, i, z - 2, x - 2 + i, i, z + 1, Blocks.RED_WOOL);
            s.fill(x + 2 - i, i, z - 2, x + 2 - i, i, z + 1, Blocks.RED_WOOL);
        }
        s.fill(x, 3, z - 2, x, 3, z + 1, Blocks.RED_WOOL);
    }

    void camp(ServerPlayer p) {
        Direction forward = p.getDirection();
        Site s = new Site(p.level(), p.blockPosition().relative(forward, 10), forward);
        s.fill(-8, 0, -6, 8, 5, 8, Blocks.AIR);
        s.fill(-8, -1, -6, 8, -1, 8, Blocks.COARSE_DIRT);
        tent(s, -5, 4);
        tent(s, 0, 5);
        tent(s, 5, 4);
        s.set(0, 0, 0, Blocks.CAMPFIRE);
        for (int x : new int[]{-8, 8}) {
            s.set(x, 0, -6, Blocks.OAK_FENCE);
            s.set(x, 1, -6, Blocks.LANTERN);
        }
        npc(p, "captain", s.at(-4, 0, 1));
        npc(p, "merchant", s.at(4, 0, 1));
        npc(p, "sage", s.at(0, 0, 3));
    }
}
