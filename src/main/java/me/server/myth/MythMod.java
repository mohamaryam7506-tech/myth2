package me.server.myth;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.serialization.Codec;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.util.Unit;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimMaterials;
import net.minecraft.world.item.equipment.trim.TrimPatterns;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

public class MythMod implements ModInitializer {

    static final AttachmentType<Integer> MANA = AttachmentRegistry.create(
            id("mana"), b -> b.persistent(Codec.INT).copyOnDeath());
    private static final AttachmentType<Integer> MAX_MANA = AttachmentRegistry.create(
            id("max_mana"), b -> b.persistent(Codec.INT).copyOnDeath());
    private static final AttachmentType<Long> REVIVE_AT = AttachmentRegistry.create(
            id("revive_at"), b -> b.persistent(Codec.LONG).copyOnDeath());

    private static final ArmorMaterial PHOENIX = new ArmorMaterial(
            40,
            Map.of(ArmorType.HELMET, 3, ArmorType.CHESTPLATE, 8, ArmorType.LEGGINGS, 6, ArmorType.BOOTS, 3),
            15,
            SoundEvents.ARMOR_EQUIP_NETHERITE,
            3.0f,
            0.1f,
            ItemTags.REPAIRS_NETHERITE_ARMOR,
            ResourceKey.create(EquipmentAssets.ROOT_ID, id("phoenix")));

    private static final class State {
        boolean shieldsOn, noFall;
        int shields = 3;
        long shieldsBackAt, lastBreak;
        final long[] readyAt = new long[8];
        long nullUntil, holeUntil, sneakStart;
        final Map<String, Integer> selected = new HashMap<>();
        boolean sneaking, used, held;
        Vec3 hole;
        ServerLevel holeLevel;
        final List<Entity> displays = new ArrayList<>();

        void hide() {
            displays.forEach(Entity::discard);
            displays.clear();
        }
    }

    private final Map<UUID, State> states = new HashMap<>();
    private final Swords swords = new Swords(this);
    private Item helmet, chestplate, leggings, boots, manaEye, guideBook;
    Item voidSword, soulSword, stormKatana;
    private long ticks;
    private final Bosses bosses = new Bosses(swords);
    private Item[] sigils, hearts;
    private Item fortressBlueprint, campBlueprint;
    private final Kingdom kingdom = new Kingdom(swords);
    private static final AttachmentType<Integer> HEARTS = AttachmentRegistry.create(
            id("hearts"), b -> b.persistent(Codec.INT).copyOnDeath());

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("myth", path);
    }

    private static Item register(String name, Function<Item.Properties, Item> factory) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
    }

    private static Item armor(String name, ArmorType type) {
        return register(name, p -> new Item(p.humanoidArmor(PHOENIX, type).fireResistant()
                .component(DataComponents.UNBREAKABLE, Unit.INSTANCE)));
    }

    private final class ManaEye extends Item {
        ManaEye(Item.Properties properties) {
            super(properties);
        }

        @Override
        public InteractionResult use(Level level, Player user, InteractionHand hand) {
            if (user instanceof ServerPlayer player) {
                int max = Math.min(1000, maxMana(player) + 5);
                player.setAttached(MAX_MANA, max);
                player.setAttached(MANA, Math.min(max, mana(player) + 5));
                player.getItemInHand(hand).shrink(1);
            }
            return InteractionResult.SUCCESS;
        }
    }

    private final class GuideBook extends Item {
        GuideBook(Item.Properties properties) {
            super(properties);
        }

        @Override
        public InteractionResult use(Level level, Player user, InteractionHand hand) {
            if (user instanceof ServerPlayer player) {
                GuideMenu.open(player, helmet, chestplate, leggings, boots, voidSword, soulSword, stormKatana);
            }
            return InteractionResult.SUCCESS;
        }
    }

    private Item sword(String name) {
        return register(name, p -> new Item(p.sword(ToolMaterial.NETHERITE, 3.0f, -2.4f).fireResistant()
                .component(DataComponents.UNBREAKABLE, Unit.INSTANCE)));
    }

    static int mana(ServerPlayer p) {
        return p.getAttachedOrElse(MANA, 100);
    }

    private static int maxMana(ServerPlayer p) {
        return p.getAttachedOrElse(MAX_MANA, 100);
    }

    private static boolean wears(ServerPlayer p, EquipmentSlot slot, Item item) {
        return mana(p) > 0 && p.getItemBySlot(slot).is(item);
    }

    private State state(ServerPlayer p) {
        return states.computeIfAbsent(p.getUUID(), k -> new State());
    }

    @Override
    public void onInitialize() {
        helmet = armor("helmet", ArmorType.HELMET);
        chestplate = armor("chestplate", ArmorType.CHESTPLATE);
        leggings = armor("leggings", ArmorType.LEGGINGS);
        boots = armor("boots", ArmorType.BOOTS);
        manaEye = register("mana_eye", ManaEye::new);
        guideBook = register("guide_book", p -> new GuideBook(p.stacksTo(1)));
        voidSword = sword("void_sword");
        soulSword = sword("soul_sword");
        stormKatana = sword("storm_katana");

        sigils = new Item[Bosses.NAMES.length];
        hearts = new Item[Bosses.NAMES.length];
        for (int i = 0; i < Bosses.NAMES.length; i++) {
            int boss = i;
            sigils[i] = register(Bosses.NAMES[i] + "_sigil", p -> new Sigil(p.stacksTo(16), boss));
            hearts[i] = register(Bosses.NAMES[i] + "_heart", p -> new Heart(p.stacksTo(16).fireResistant(), boss));
        }

        fortressBlueprint = register("fortress_blueprint", p -> new Blueprint(p.stacksTo(1), true));
        campBlueprint = register("camp_blueprint", p -> new Blueprint(p.stacksTo(1), false));
        kingdom.register(manaEye, guideBook, sigils);

        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("tab"), FabricItemGroup.builder()
                .title(Component.translatable("itemGroup.myth"))
                .icon(() -> new ItemStack(voidSword))
                .displayItems((parameters, output) -> {
                    for (Item item : kit()) output.accept(item);
                })
                .build());

        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(
                Commands.literal("myth")
                        .then(Commands.literal("fill").executes(c -> run(c.getSource(), "Mana filled",
                                p -> p.setAttached(MANA, maxMana(p)))))
                        .then(Commands.literal("empty").executes(c -> run(c.getSource(), "Mana emptied",
                                p -> p.setAttached(MANA, 0))))
                        .then(Commands.literal("add")
                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 1000))
                                        .executes(c -> {
                                            int amount = IntegerArgumentType.getInteger(c, "amount");
                                            return run(c.getSource(), "Added " + amount + " mana", p -> {
                                                int max = Math.min(1000, maxMana(p) + amount);
                                                p.setAttached(MAX_MANA, max);
                                                p.setAttached(MANA, Math.min(max, mana(p) + amount));
                                            });
                                        })))
                        .then(Commands.literal("reset").executes(c -> run(c.getSource(), "Mana reset to 100", p -> {
                            p.setAttached(MAX_MANA, 100);
                            p.setAttached(MANA, 100);
                        })))
                        .then(Commands.literal("cooldowns").executes(c -> run(c.getSource(), "Cooldowns cleared", p -> {
                            State state = state(p);
                            Arrays.fill(state.readyAt, 0L);
                            state.shieldsBackAt = 0L;
                            p.setAttached(REVIVE_AT, 0L);
                            swords.resetCooldowns(p);
                        })))
                        .then(Commands.literal("kit").executes(c -> run(c.getSource(), "Kit given", p -> {
                            for (Item item : kit()) p.getInventory().add(new ItemStack(item));
                        })))));

        registerSpawnCommands();
        bosses.register();

        PayloadTypeRegistry.playC2S().register(AbilityPayload.TYPE, AbilityPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(AbilityPayload.TYPE,
                (payload, context) -> use(context.player(), payload.ability()));

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ticks++;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) tick(player);
            bosses.tick(ticks);
            kingdom.tick(server, ticks);
            swords.tickSkins();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            state(handler.getPlayer()).hide();
            swords.clear(handler.getPlayer());
            kingdom.leave(handler.getPlayer());
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            states.values().forEach(State::hide);
            bosses.clear();
            kingdom.clear();
            swords.clearAll(server.getPlayerList().getPlayers());
            swords.tickSkins();
        });

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
                !swords.isDomainBlock(level, pos));

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            // الوحوش ما تتحرقش
            if (entity.getTags().contains("myth_minion") && source.is(DamageTypeTags.IS_FIRE)) return false;
            if (source.getEntity() instanceof ServerPlayer attacker && entity != attacker) swords.onDamage(entity, attacker);
            if (!(entity instanceof ServerPlayer player)) return true;
            // وحوشك ما تأذيكش
            if (source.getEntity() != null && swords.isMinionOf(player, source.getEntity())) return false;
            State s = state(player);
            if (s.noFall && source.is(DamageTypeTags.IS_FALL)) {
                s.noFall = false;
                return false;
            }
            // ما تتأذاش من الانفجارات تاعك
            if (source.getEntity() == player && source.is(DamageTypeTags.IS_EXPLOSION)
                    && (wears(player, EquipmentSlot.HEAD, helmet) || wears(player, EquipmentSlot.FEET, boots) || player.getMainHandItem().is(voidSword))) {
                return false;
            }
            if (source.getEntity() != null && swords.absorb(player, source, amount)) return false;
            if (!wears(player, EquipmentSlot.CHEST, chestplate) || nullified(player)) return true;
            if (source.is(DamageTypeTags.IS_FIRE)) return false;
            if (!s.shieldsOn || s.shields == 0 || source.getEntity() == null) return true;
            long now = System.currentTimeMillis();
            if (source.getDirectEntity() instanceof LivingEntity attacker
                    && attacker.getMainHandItem().is(ItemTags.AXES) && now - s.lastBreak > 500) {
                s.lastBreak = now;
                if (s.shields == 3) s.shieldsBackAt = now + 120_000L;
                s.shields--;
                sound(player, SoundEvents.SHIELD_BREAK.value());
            }
            return false;
        });

        // العنقاء
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!(entity instanceof ServerPlayer player) || !wears(player, EquipmentSlot.CHEST, chestplate)
                    || nullified(player)) return true;
            long now = System.currentTimeMillis();
            if (now < player.getAttachedOrElse(REVIVE_AT, 0L)) return true;
            player.setAttached(REVIVE_AT, now + 20 * 60 * 1000L);
            player.setHealth(player.getMaxHealth());
            player.clearFire();
            player.level().sendParticles(ParticleTypes.FLAME,
                    player.getX(), player.getY() + 1, player.getZ(), 200, 0.5, 1, 0.5, 0.1);
            player.displayClientMessage(Component.literal("Phoenix!"), true);
            return false;
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (source.getEntity() instanceof ServerPlayer killer) swords.onDeath(entity, killer);
            int boss = bosses.indexOf(entity);
            if (boss >= 0 && entity.level() instanceof ServerLevel world) { // الغنيمة
                entity.spawnAtLocation(world, new ItemStack(hearts[boss]));
                entity.spawnAtLocation(world, new ItemStack(manaEye, 16));
            }
            if (entity instanceof Enemy && source.getEntity() instanceof ServerPlayer
                    && entity.level() instanceof ServerLevel level && entity.getRandom().nextFloat() < 0.2f) {
                entity.spawnAtLocation(level, new ItemStack(manaEye));
            }
        });
    }

    private List<Item> kit() {
        List<Item> list = new ArrayList<>(List.of(helmet, chestplate, leggings, boots,
                voidSword, soulSword, stormKatana, manaEye, guideBook));
        list.addAll(List.of(sigils));
        list.addAll(List.of(hearts));
        list.add(fortressBlueprint);
        list.add(campBlueprint);
        return list;
    }

    // المخطط: يبني القلعة ولا المعسكر قدامك
    private final class Blueprint extends Item {
        private final boolean fortress;

        Blueprint(Item.Properties properties, boolean fortress) {
            super(properties);
            this.fortress = fortress;
        }

        @Override
        public InteractionResult use(Level level, Player user, InteractionHand hand) {
            if (user instanceof ServerPlayer player) {
                if (fortress) kingdom.fortress(player);
                else kingdom.camp(player);
                if (!player.isCreative()) player.getItemInHand(hand).shrink(1);
            }
            return InteractionResult.SUCCESS;
        }
    }

    // ختم البوص: كليك يمين ويخرج قدامك
    private final class Sigil extends Item {
        private final int boss;

        Sigil(Item.Properties properties, int boss) {
            super(properties);
            this.boss = boss;
        }

        @Override
        public InteractionResult use(Level level, Player user, InteractionHand hand) {
            if (user instanceof ServerPlayer player && bosses.summon(player, boss) && !player.isCreative()) {
                player.getItemInHand(hand).shrink(1);
            }
            return InteractionResult.SUCCESS;
        }
    }

    // قلب الوحش: +100 مانا قصوى و +4 قلوب (مرة لكل بوص)
    private final class Heart extends Item {
        private final int boss;

        Heart(Item.Properties properties, int boss) {
            super(properties);
            this.boss = boss;
        }

        @Override
        public InteractionResult use(Level level, Player user, InteractionHand hand) {
            if (user instanceof ServerPlayer player) {
                int eaten = player.getAttachedOrElse(HEARTS, 0);
                if ((eaten & (1 << boss)) != 0) {
                    player.displayClientMessage(Component.literal("You already absorbed this heart"), true);
                    return InteractionResult.SUCCESS;
                }
                player.setAttached(HEARTS, eaten | (1 << boss));
                int max = Math.min(1000, maxMana(player) + 100);
                player.setAttached(MAX_MANA, max);
                player.setAttached(MANA, max);
                player.getItemInHand(hand).shrink(1);
                sound(player, SoundEvents.BEACON_ACTIVATE);
                player.displayClientMessage(Component.literal("+4 hearts, +100 max mana"), true);
            }
            return InteractionResult.SUCCESS;
        }
    }

    private void bonusHearts(ServerPlayer p) {
        var health = p.getAttribute(Attributes.MAX_HEALTH);
        int count = Integer.bitCount(p.getAttachedOrElse(HEARTS, 0));
        if (health == null || count == 0) return;
        Identifier key = id("boss_hearts");
        var current = health.getModifier(key);
        if (current != null && current.amount() == count * 8.0) return;
        health.removeModifier(key);
        health.addTransientModifier(new AttributeModifier(key, count * 8.0, AttributeModifier.Operation.ADD_VALUE));
    }

    // /myth summon <beast> | boss <name> | give <item>
    private void registerSpawnCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> {
            var summon = Commands.literal("summon");
            String[] beasts = {"rabbit", "bird", "wolves", "armor", "magma"};
            for (int i = 0; i < beasts.length; i++) {
                int beast = i;
                summon.then(Commands.literal(beasts[i]).executes(c -> run(c.getSource(), "Summoned",
                        p -> swords.summonByCommand(p, beast))));
            }
            var boss = Commands.literal("boss");
            for (int i = 0; i < Bosses.NAMES.length; i++) {
                int index = i;
                boss.then(Commands.literal(Bosses.NAMES[i]).executes(c -> run(c.getSource(), "Boss summoned",
                        p -> bosses.summon(p, index))));
                summon.then(Commands.literal(Bosses.NAMES[i]).executes(c -> run(c.getSource(), "Boss summoned",
                        p -> bosses.summon(p, index))));
            }
            var give = Commands.literal("give");
            for (Item item : kit()) {
                String name = BuiltInRegistries.ITEM.getKey(item).getPath();
                give.then(Commands.literal(name).executes(c -> run(c.getSource(), "Given " + name,
                        p -> p.getInventory().add(new ItemStack(item)))));
            }
            var build = Commands.literal("build")
                    .then(Commands.literal("fortress").executes(c -> run(c.getSource(), "Fortress built", kingdom::fortress)))
                    .then(Commands.literal("camp").executes(c -> run(c.getSource(), "Camp built", kingdom::camp)));
            var hire = Commands.literal("hire");
            for (int i = 0; i < Kingdom.SOLDIERS.length; i++) {
                int type = i;
                hire.then(Commands.literal(Kingdom.SOLDIERS[i]).executes(c -> run(c.getSource(), "Hired",
                        p -> kingdom.hire(p, type))));
            }
            var npc = Commands.literal("npc");
            for (String name : Kingdom.NPCS) {
                npc.then(Commands.literal(name).executes(c -> run(c.getSource(), "NPC placed",
                        p -> kingdom.npc(p, name, p.blockPosition().relative(p.getDirection(), 2)))));
            }
            dispatcher.register(Commands.literal("myth").then(summon).then(boss).then(give)
                    .then(build).then(hire).then(npc));
        });
    }

    private int run(CommandSourceStack source, String message, Consumer<ServerPlayer> action) {
        ServerPlayer player = source.getPlayer();
        if (player == null) return 0;
        if (!player.isCreative()) {
            player.displayClientMessage(Component.literal("Creative mode only"), false);
            return 0;
        }
        action.accept(player);
        player.displayClientMessage(Component.literal(message), false);
        return 1;
    }

    static void sound(ServerPlayer p, net.minecraft.sounds.SoundEvent event) {
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), event, SoundSource.PLAYERS, 1f, 1f);
    }

    // تلوينة الواردن بلون خاص لكل قطعة
    private void trim(ServerPlayer p, ItemStack stack, ResourceKey<TrimMaterial> material) {
        if (stack.has(DataComponents.TRIM)) return;
        var access = p.level().registryAccess();
        stack.set(DataComponents.TRIM, new ArmorTrim(
                access.lookupOrThrow(Registries.TRIM_MATERIAL).getOrThrow(material),
                access.lookupOrThrow(Registries.TRIM_PATTERN).getOrThrow(TrimPatterns.WARD)));
    }

    private void tick(ServerPlayer p) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = p.getItemBySlot(slot);
            if (stack.is(helmet)) trim(p, stack, TrimMaterials.GOLD);
            else if (stack.is(chestplate)) trim(p, stack, TrimMaterials.REDSTONE);
            else if (stack.is(leggings)) trim(p, stack, TrimMaterials.EMERALD);
            else if (stack.is(boots)) trim(p, stack, TrimMaterials.AMETHYST);
        }
        gestures(p);
        ItemStack inHand = p.getMainHandItem();
        if (inHand.is(voidSword) || inHand.is(soulSword) || inHand.is(stormKatana)) sharpen(p, inHand);
        tickHole(p, state(p));
        if (ticks % 20 == 0) bonusHearts(p);
        swords.tick(p, ticks);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = p.getItemBySlot(slot);
            if (stack.is(helmet) || stack.is(chestplate) || stack.is(leggings) || stack.is(boots)) protect(p, stack);
        }
        if (ticks % 20 == 0) {
            boolean nulling = state(p).nullUntil > System.currentTimeMillis();
            int value = Math.max(0, Math.min(maxMana(p), mana(p) + (nulling ? -1 : 1)));
            if (value == 0) state(p).nullUntil = 0;
            p.setAttached(MANA, value);
            if (p.getItemBySlot(EquipmentSlot.HEAD).is(helmet) || p.getItemBySlot(EquipmentSlot.CHEST).is(chestplate)
                    || p.getMainHandItem().is(voidSword) || p.getMainHandItem().is(soulSword)
                    || p.getMainHandItem().is(stormKatana)
                    || p.getItemBySlot(EquipmentSlot.LEGS).is(leggings) || p.getItemBySlot(EquipmentSlot.FEET).is(boots)) {
                String[] names = skills(p);
                String skill = names == null ? ""
                        : "  |  " + names[state(p).selected.getOrDefault(skillKey(p), 0) % names.length];
                p.displayClientMessage(Component.literal("Mana " + value + " / " + maxMana(p) + skill), true);
            }
        }

        State s = state(p);
        if (s.shields < 3 && System.currentTimeMillis() >= s.shieldsBackAt) s.shields = 3;
        if (!p.isAlive() || !s.shieldsOn || !wears(p, EquipmentSlot.CHEST, chestplate)) {
            s.hide();
            return;
        }
        ServerLevel level = p.level();
        if (s.displays.stream().anyMatch(d -> d.isRemoved() || d.level() != level)) s.hide();
        while (s.displays.size() > s.shields) s.displays.remove(s.displays.size() - 1).discard();
        while (s.displays.size() < s.shields) {
            Entity display = EntityType.ITEM_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
            if (display == null) return;
            display.getSlot(0).set(new ItemStack(Items.SHIELD));
            display.setPos(p.getX(), p.getY() + 1, p.getZ());
            level.addFreshEntity(display);
            s.displays.add(display);
        }
        for (int i = 0; i < s.displays.size(); i++) {
            double a = ticks * 0.12 + i * 2 * Math.PI / s.displays.size();
            Entity display = s.displays.get(i);
            display.setPos(p.getX() + Math.cos(a) * 1.2, p.getY() + 1, p.getZ() + Math.sin(a) * 1.2);
            display.setYRot((float) Math.toDegrees(a) - 90);
        }
    }

    private boolean ready(ServerPlayer p, State s, int ability, int seconds) {
        long now = System.currentTimeMillis();
        if (now < s.readyAt[ability]) {
            p.displayClientMessage(Component.literal("Cooldown: " + ((s.readyAt[ability] - now) / 1000 + 1) + "s"), true);
            return false;
        }
        s.readyAt[ability] = now + seconds * 1000L;
        return true;
    }

    private void use(ServerPlayer p, int ability) {
        if (!p.isAlive() || p.isSpectator()) return;
        State s = state(p);
        ServerLevel level = p.level();

        if (ability >= 10) {
            swordInput(p, s, ability);
            return;
        }
        if (nullified(p)) {
            p.displayClientMessage(Component.literal("Abilities nullified!"), true);
            return;
        }

        if (ability == 0 && wears(p, EquipmentSlot.HEAD, helmet) && ready(p, s, 0, 60)) {
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4;
                PrimedTnt tnt = new PrimedTnt(level, p.getX() + Math.cos(a) * 4, p.getY() + 0.5,
                        p.getZ() + Math.sin(a) * 4, p);
                tnt.setFuse(30);
                level.addFreshEntity(tnt);
            }
        } else if (ability == 1 && wears(p, EquipmentSlot.HEAD, helmet) && ready(p, s, 1, 60)) {
            Vec3 look = p.getLookAngle();
            for (int i = 0; i < 20; i++) {
                Vec3 spread = new Vec3(p.getRandom().nextDouble() - 0.5, p.getRandom().nextDouble() - 0.5,
                        p.getRandom().nextDouble() - 0.5).scale(0.25);
                shoot(p, EntityType.WIND_CHARGE, p.getEyePosition().add(look), look.scale(1.4).add(spread));
            }
        } else if (ability == 2 && wears(p, EquipmentSlot.CHEST, chestplate)) {
            s.shieldsOn = !s.shieldsOn;
            p.displayClientMessage(Component.literal(s.shieldsOn ? "Shields ON" : "Shields OFF"), true);
        } else if (ability == 3 && wears(p, EquipmentSlot.LEGS, leggings) && ready(p, s, 3, 50)) {
            push(p, 5);
            Vec3 look = p.getLookAngle();
            p.setDeltaMovement(look.x * 0.5, 1.0, look.z * 0.5);
            p.hurtMarked = true;
            s.noFall = true;
        } else if (ability == 4 && wears(p, EquipmentSlot.FEET, boots) && ready(p, s, 4, 60)) {
            push(p, 8);
            sound(p, SoundEvents.GENERIC_EXPLODE.value());
            for (int i = 0; i < 8; i++) {
                Vec3 sky = new Vec3(p.getX() + p.getRandom().nextDouble() * 16 - 8, p.getY() + 25 + i * 2,
                        p.getZ() + p.getRandom().nextDouble() * 16 - 8);
                shoot(p, EntityType.FIREBALL, sky, new Vec3(0, -1, 0));
            }
        }
    }

    // ---------------- Void Sword ----------------

    boolean nullified(ServerPlayer target) {
        long now = System.currentTimeMillis();
        for (ServerPlayer other : target.level().players()) {
            if (other != target && state(other).nullUntil > now && other.distanceToSqr(target) <= 25) return true;
        }
        return false;
    }

    boolean pay(ServerPlayer p, int cost) {
        if (mana(p) < cost) {
            p.displayClientMessage(Component.literal("Not enough mana (" + cost + ")"), true);
            return false;
        }
        p.setAttached(MANA, mana(p) - cost);
        return true;
    }

    private void voidNullify(ServerPlayer p, State s) {
        if (mana(p) >= 10 && ready(p, s, 5, 60)) {
            pay(p, 10);
            s.nullUntil = System.currentTimeMillis() + 30_000L;
            sound(p, SoundEvents.BEACON_DEACTIVATE);
        }
    }

    private void voidSwap(ServerPlayer p) {
        Entity target = lookingAt(p, 30);
        if (target == null || !pay(p, 10)) return;
        Vec3 mine = p.position();
        Vec3 theirs = target.position();
        p.teleportTo(theirs.x, theirs.y, theirs.z);
        target.teleportTo(mine.x, mine.y, mine.z);
        sound(p, SoundEvents.ENDERMAN_TELEPORT);
    }

    private void voidHole(ServerPlayer p, State s) {
        if (s.hole == null && mana(p) >= 60 && ready(p, s, 7, 60)) {
            pay(p, 60);
            s.holeUntil = System.currentTimeMillis() + 10_000L;
            s.holeLevel = p.level();
            s.hole = p.getEyePosition().add(p.getLookAngle().scale(12));
            Vec3 c = s.hole; // سحابة كحلة مرعبة
            p.level().sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 500, 2.5, 2.0, 2.5, 0.02);
            p.level().sendParticles(ParticleTypes.SQUID_INK, c.x, c.y, c.z, 400, 1.5, 1.5, 1.5, 0.15);
            p.level().playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 1.5f, 0.6f);
        }
    }

    // ---------------- F5 / Alt ----------------

    private String[] skills(ServerPlayer p) {
        ItemStack held = p.getMainHandItem();
        if (held.is(voidSword)) return new String[]{"Nullify", "Void Swap", "Black Hole"};
        if (held.is(soulSword)) {
            return swords.beastMode(p)
                    ? new String[]{"Rabbit Army", "Storm Bird", "Fire & Ice Wolves", "Living Armor", "Magma Titan"}
                    : new String[]{"Homing Soul", "Soul Warriors"};
        }
        if (held.is(stormKatana)) {
            return swords.lightningMode(p)
                    ? new String[]{"Storm Golem", "Domain"}
                    : new String[]{"Nature Spirits", "Roots", "Healing Hands"};
        }
        return null;
    }

    private String skillKey(ServerPlayer p) {
        ItemStack held = p.getMainHandItem();
        if (held.is(voidSword)) return "void";
        if (held.is(soulSword)) return swords.beastMode(p) ? "beast" : "soul";
        return swords.lightningMode(p) ? "lightning" : "nature";
    }

    private void swordInput(ServerPlayer p, State s, int input) {
        if (input == 12) { // طلقت Alt
            endHole(p, s);
            return;
        }
        String[] names = skills(p);
        if (names == null) return;
        String key = skillKey(p);
        int selected = s.selected.getOrDefault(key, 0) % names.length;
        if (input == 10) { // F5
            selected = (selected + 1) % names.length;
            s.selected.put(key, selected);
            if (key.equals("beast")) swords.selectBeast(p, selected);
            else p.displayClientMessage(Component.literal("Skill: " + names[selected]), true);
            return;
        }
        s.used = true;
        if (mana(p) == 0 || nullified(p)) {
            p.displayClientMessage(Component.literal("Abilities blocked"), true);
            return;
        }
        switch (key) {
            case "void" -> {
                if (selected == 0) voidNullify(p, s);
                else if (selected == 1) voidSwap(p);
                else voidHole(p, s);
            }
            case "soul" -> swords.soulUse(p, selected == 1);
            case "beast" -> {
                swords.selectBeast(p, selected);
                swords.soulUse(p, false);
            }
            default -> swords.katanaSkill(p, selected);
        }
    }

    // Shift لمدة 5 ثواني = تبدل الطور
    private void gestures(ServerPlayer p) {
        State s = state(p);
        long now = System.currentTimeMillis();
        boolean down = p.isShiftKeyDown() && !p.isPassenger();
        if (down && !s.sneaking) {
            s.sneakStart = now;
            s.used = false;
            s.held = false;
        } else if (down && !s.used && !s.held && now - s.sneakStart >= 5000) {
            s.held = true;
            if (mana(p) > 0 && !nullified(p)) swords.hold(p);
        }
        s.sneaking = down;
    }

    // Sharpness V
    private void sharpen(ServerPlayer p, ItemStack stack) {
        var sharpness = p.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SHARPNESS);
        if (stack.getEnchantments().getLevel(sharpness) < 5) stack.enchant(sharpness, 5);
    }

    // Protection V
    private void protect(ServerPlayer p, ItemStack stack) {
        var protection = p.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.PROTECTION);
        if (stack.getEnchantments().getLevel(protection) < 5) stack.enchant(protection, 5);
    }

    Entity lookingAt(ServerPlayer p, double range) {
        Vec3 from = p.getEyePosition();
        Vec3 to = from.add(p.getLookAngle().scale(range));
        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(range))) {
            if (e.getType() == EntityType.ITEM_DISPLAY) continue;
            var hit = e.getBoundingBox().inflate(0.3).clip(from, to);
            if (hit.isPresent() && from.distanceToSqr(hit.get()) < bestDistance) {
                best = e;
                bestDistance = from.distanceToSqr(hit.get());
            }
        }
        return best;
    }

    private void tickHole(ServerPlayer p, State s) {
        if (s.hole == null) return;
        if (!p.isAlive() || p.level() != s.holeLevel || nullified(p)) {
            s.hole = null;
            return;
        }
        if (System.currentTimeMillis() >= s.holeUntil) {
            endHole(p, s);
            return;
        }
        ServerLevel level = p.level();
        // يتبع وين تشوف
        Vec3 goal = p.getEyePosition().add(p.getLookAngle().scale(12));
        s.hole = s.hole.add(goal.subtract(s.hole).scale(0.25));
        Vec3 c = s.hole;
        level.sendParticles(ParticleTypes.SQUID_INK, c.x, c.y, c.z, 40, 0.8, 0.8, 0.8, 0.01);
        level.sendParticles(ParticleTypes.PORTAL, c.x, c.y, c.z, 60, 1.5, 1.5, 1.5, 0.5);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 45, 2.2, 1.6, 2.2, 0.01);
        for (int i = 0; i < 24; i++) { // حلقة دوامة
            double a = ticks * 0.3 + i * Math.PI / 12;
            double r = 2.0 + (i % 3) * 0.8;
            level.sendParticles(ParticleTypes.SQUID_INK, c.x + Math.cos(a) * r, c.y + Math.sin(a * 0.5) * 0.6,
                    c.z + Math.sin(a) * r, 2, 0.1, 0.1, 0.1, 0.0);
        }
        for (Entity e : level.getEntities(p, p.getBoundingBox().move(c.subtract(p.position())).inflate(8))) {
            if (e.getType() == EntityType.ITEM_DISPLAY) continue;
            Vec3 pull = c.subtract(e.position());
            if (pull.length() > 8) continue;
            e.setDeltaMovement(e.getDeltaMovement().add(pull.normalize().scale(0.15)));
            e.hurtMarked = true;
            if (ticks % 10 == 0 && e instanceof LivingEntity living && pull.length() < 3) {
                living.hurtServer(level, level.damageSources().indirectMagic(p, p), 8f);
            }
        }
    }

    private void endHole(ServerPlayer p, State s) {
        if (s.hole == null) return;
        Vec3 c = s.hole;
        s.hole = null;
        s.holeLevel.explode(p, c.x, c.y, c.z, 6f, Level.ExplosionInteraction.TNT);
    }

    private void shoot(ServerPlayer owner, EntityType<?> type, Vec3 from, Vec3 velocity) {
        Entity entity = type.create(owner.level(), EntitySpawnReason.TRIGGERED);
        if (entity == null) return;
        entity.setPos(from.x, from.y, from.z);
        entity.setDeltaMovement(velocity);
        if (entity instanceof Projectile projectile) projectile.setOwner(owner);
        owner.level().addFreshEntity(entity);
    }

    private void push(ServerPlayer p, double radius) {
        for (LivingEntity other : p.level().getEntitiesOfClass(LivingEntity.class,
                p.getBoundingBox().inflate(radius, 3, radius), e -> e != p)) {
            Vec3 away = other.position().subtract(p.position()).multiply(1, 0, 1).normalize().scale(1.3);
            other.setDeltaMovement(away.x, 0.7, away.z);
            other.hurtMarked = true;
        }
    }
}
