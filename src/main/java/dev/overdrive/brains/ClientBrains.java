package dev.overdrive.brains;

import java.util.Map;
import java.util.Set;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.Activity;
import net.minecraft.entity.ai.brain.Brain;
import net.minecraft.entity.mob.BreezeEntity;
import net.minecraft.entity.mob.CreakingEntity;
import net.minecraft.entity.mob.HoglinEntity;
import net.minecraft.entity.mob.PiglinBruteEntity;
import net.minecraft.entity.mob.PiglinEntity;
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
import net.minecraft.world.World;

/**
 * Brains of entities in the client's world. The game gives a villager, piglin or allay its whole AI when it is
 * created: a few hundred task objects. On a server connection that happens in the client too, for every such entity
 * a spawn packet brings, although only the server ever runs a brain ({@code Brain.tick} takes a server world). For a
 * crowd of villagers arriving with a join it is 10 to 50 ms of one frame.
 *
 * <p>So in a client world these entities get the same brain without the tasks: the same memories and sensors, so
 * every question about a memory is answered as before, and the activities the game's own set-up starts with.
 */
public final class ClientBrains {
    /**
     * The entity classes whose brain set-up was read (1.21.4) and does nothing but add tasks and choose the starting
     * activities, with the activity each starts in. Exact classes only: an entity of a mod that extends one of
     * them may do more in its own set-up and keeps the game's way. The warden is left out because its memories are
     * not listed where the others' are.
     */
    private static final Map<Class<?>, Activity> START = Map.ofEntries(
            Map.entry(VillagerEntity.class, Activity.IDLE),
            Map.entry(PiglinEntity.class, Activity.IDLE),
            Map.entry(PiglinBruteEntity.class, Activity.IDLE),
            Map.entry(HoglinEntity.class, Activity.IDLE),
            Map.entry(ZoglinEntity.class, Activity.IDLE),
            Map.entry(AllayEntity.class, Activity.IDLE),
            Map.entry(ArmadilloEntity.class, Activity.IDLE),
            Map.entry(AxolotlEntity.class, Activity.IDLE),
            Map.entry(CamelEntity.class, Activity.IDLE),
            Map.entry(FrogEntity.class, Activity.IDLE),
            Map.entry(GoatEntity.class, Activity.IDLE),
            Map.entry(SnifferEntity.class, Activity.IDLE),
            Map.entry(TadpoleEntity.class, Activity.IDLE),
            Map.entry(CreakingEntity.class, Activity.IDLE),
            Map.entry(BreezeEntity.class, Activity.FIGHT));

    private static volatile boolean used;

    private ClientBrains() {
    }

    /** True for an entity of one of the known classes that is being created in a client world. */
    public static boolean applies(LivingEntity entity) {
        World world = entity.getWorld();
        return world != null && world.isClient && START.containsKey(entity.getClass());
    }

    /** Gives a brain that has only its memories and sensors the activities the game's set-up would start it with. */
    public static Brain<?> withoutTasks(LivingEntity entity, Brain<?> brain) {
        brain.setCoreActivities(Set.of(Activity.CORE));
        brain.setDefaultActivity(START.get(entity.getClass()));
        brain.resetPossibleActivities();
        used = true;
        return brain;
    }

    /** True once a brain has been made this way; for the log. */
    public static boolean used() {
        return used;
    }
}
