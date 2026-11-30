package dev.overdrive.preload;

import java.lang.reflect.Method;
import java.util.function.Predicate;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;

/** Asks the game's class loader whether it has loaded a class, without loading it. Java has no public way to ask. */
final class LoadedClasses {
    private LoadedClasses() {
    }

    /** @return the question as a function of the class name, or null when this Fabric Loader offers no way to ask */
    static Predicate<String> of(ClassLoader loader) {
        try {
            // Fabric Loader's class loader hands out the JVM's own answer under this name.
            Method find = loader.getClass().getMethod("findLoadedClassFwd", String.class);
            find.setAccessible(true);
            find.invoke(loader, "java.lang.Object");
            return name -> {
                try {
                    return find.invoke(loader, name) != null;
                } catch (ReflectiveOperationException | RuntimeException e) {
                    return false;
                }
            };
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // fall through to the slower way
        }
        try {
            FabricLauncherBase.getLauncher().isClassLoaded("java.lang.Object");
            return name -> FabricLauncherBase.getLauncher().isClassLoaded(name);
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }
}
