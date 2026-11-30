package dev.overdrive.brains;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.Activity;
import net.minecraft.entity.ai.brain.Brain;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.mob.BreezeEntity;
import net.minecraft.entity.mob.CreakingEntity;
import net.minecraft.entity.mob.HoglinEntity;
import net.minecraft.entity.mob.PiglinBruteEntity;
import net.minecraft.entity.mob.PiglinEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.mob.ZoglinEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.ArmadilloEntity;
import net.minecraft.entity.passive.AxolotlEntity;
import net.minecraft.entity.passive.CamelEntity;
import net.minecraft.entity.passive.FrogEntity;
import net.minecraft.entity.passive.GoatEntity;
import net.minecraft.entity.passive.SnifferEntity;
import net.minecraft.entity.passive.TadpoleEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.world.Difficulty;
import net.minecraft.world.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

/**
 * The game's real entities, built by their real constructors with the mixin applied by Fabric Loader. The world they
 * are built in is an empty shell (a real one needs a running game): only "is this the client's world" and the clock
 * are there, which is all an entity's constructor asks for.
 */
class ClientBrainTest {
    private static World clientWorld;
    private static World serverLikeWorld;

    private static final Map<String, Function<World, LivingEntity>> KNOWN = new LinkedHashMap<>();

    static {
        KNOWN.put("villager", world -> new VillagerEntity(EntityType.VILLAGER, world));
        KNOWN.put("piglin", world -> new PiglinEntity(EntityType.PIGLIN, world));
        KNOWN.put("piglin_brute", world -> new PiglinBruteEntity(EntityType.PIGLIN_BRUTE, world));
        KNOWN.put("hoglin", world -> new HoglinEntity(EntityType.HOGLIN, world));
        KNOWN.put("zoglin", world -> new ZoglinEntity(EntityType.ZOGLIN, world));
        KNOWN.put("allay", world -> new AllayEntity(EntityType.ALLAY, world));
        KNOWN.put("armadillo", world -> new ArmadilloEntity(EntityType.ARMADILLO, world));
        KNOWN.put("axolotl", world -> new AxolotlEntity(EntityType.AXOLOTL, world));
        KNOWN.put("camel", world -> new CamelEntity(EntityType.CAMEL, world));
        KNOWN.put("frog", world -> new FrogEntity(EntityType.FROG, world));
        KNOWN.put("goat", world -> new GoatEntity(EntityType.GOAT, world));
        KNOWN.put("sniffer", world -> new SnifferEntity(EntityType.SNIFFER, world));
        KNOWN.put("tadpole", world -> new TadpoleEntity(EntityType.TADPOLE, world));
        KNOWN.put("creaking", world -> new CreakingEntity(EntityType.CREAKING, world));
        KNOWN.put("breeze", world -> new BreezeEntity(EntityType.BREEZE, world));
    }

    @BeforeAll
    static void startTheGamesRegistries() throws Exception {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        clientWorld = shellWorld(true);
        serverLikeWorld = shellWorld(false);
    }

    private static World shellWorld(boolean client) throws Exception {
        Field theUnsafe = Unsafe.class.getDeclaredField("theUnsafe");
        theUnsafe.setAccessible(true);
        Unsafe unsafe = (Unsafe) theUnsafe.get(null);
        World world = (World) unsafe.allocateInstance(ClientWorld.class);
        unsafe.putBoolean(world, unsafe.objectFieldOffset(World.class.getDeclaredField("isClient")), client);
        unsafe.putObject(world, unsafe.objectFieldOffset(World.class.getDeclaredField("properties")),
                new ClientWorld.Properties(Difficulty.NORMAL, false, false));
        return world;
    }

    private static Map<?, ?> tasks(Brain<?> brain) throws Exception {
        Field tasks = Brain.class.getDeclaredField("tasks");
        tasks.setAccessible(true);
        return (Map<?, ?>) tasks.get(brain);
    }

    @Test
    void everyKnownEntityKeepsItsMemoriesAndActivitiesAndLosesItsTasks() throws Exception {
        for (Map.Entry<String, Function<World, LivingEntity>> known : KNOWN.entrySet()) {
            String name = known.getKey();
            Brain<?> game = known.getValue().apply(serverLikeWorld).getBrain();
            Brain<?> client = known.getValue().apply(clientWorld).getBrain();

            assertFalse(tasks(game).isEmpty(), name + ": the game's own brain has no tasks, the test proves nothing");
            assertTrue(tasks(client).isEmpty(), name + " still gets its tasks in a client world");
            assertEquals(game.getMemories().keySet(), client.getMemories().keySet(), name + ": other memories");
            assertTrue(client.getRunningTasks().isEmpty(), name);
            if (!name.equals("villager")) {
                // a villager's starting activity comes from its daily schedule, which only its tasks follow
                assertEquals(game.getPossibleActivities(), client.getPossibleActivities(), name + ": other activities");
            }
            assertTrue(client.hasActivity(Activity.CORE), name);
        }
    }

    @Test
    void aVillagersMemoriesAnswerAsBefore() {
        VillagerEntity villager = new VillagerEntity(EntityType.VILLAGER, clientWorld);
        Brain<VillagerEntity> brain = villager.getBrain();

        assertEquals(Optional.empty(), brain.getOptionalRegisteredMemory(MemoryModuleType.HOME));
        assertTrue(brain.hasActivity(Activity.IDLE));
        brain.remember(MemoryModuleType.LAST_WOKEN, 5L);
        assertEquals(Optional.of(5L), brain.getOptionalRegisteredMemory(MemoryModuleType.LAST_WOKEN));
        assertTrue(ClientBrains.used());
    }

    @Test
    void entitiesOutsideTheListKeepTheGamesBrain() throws Exception {
        // a mod's villager: same set-up as the game's, but not the exact class
        VillagerEntity modded = new VillagerEntity(EntityType.VILLAGER, clientWorld) {
        };
        assertFalse(tasks(modded.getBrain()).isEmpty(), "a subclass lost its tasks");

        WardenEntity warden = new WardenEntity(EntityType.WARDEN, clientWorld);
        assertFalse(tasks(warden.getBrain()).isEmpty(), "the warden lost its tasks");
        assertEquals(Optional.empty(), warden.getBrain().getOptionalRegisteredMemory(MemoryModuleType.ROAR_TARGET));
    }

    /** Not a pass/fail matter, the numbers go to the test output: what a crowd of villagers costs either way. */
    @Test
    void aCrowdOfVillagersIsCheaper() {
        for (int i = 0; i < 300; i++) {
            new VillagerEntity(EntityType.VILLAGER, serverLikeWorld);
            new VillagerEntity(EntityType.VILLAGER, clientWorld);
        }
        long start = System.nanoTime();
        for (int i = 0; i < 200; i++) {
            new VillagerEntity(EntityType.VILLAGER, serverLikeWorld);
        }
        long game = System.nanoTime() - start;
        start = System.nanoTime();
        for (int i = 0; i < 200; i++) {
            new VillagerEntity(EntityType.VILLAGER, clientWorld);
        }
        long client = System.nanoTime() - start;
        System.out.printf("200 villagers: %.1f ms with tasks, %.1f ms without%n", game / 1e6, client / 1e6);
        assertTrue(client < game, "without tasks " + client / 1e6 + " ms, with tasks " + game / 1e6 + " ms");
    }
}
