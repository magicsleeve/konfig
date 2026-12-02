package io.github.magicsleeve.konfig;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class Instances {

    private static final Map<Class<?>, Object> CACHE = new ConcurrentHashMap<>();

    private Instances() {
    }

    static <T> T of(Class<T> type) {
        return type.cast(CACHE.computeIfAbsent(type, Instances::create));
    }

    private static Object create(Class<?> type) {
        try {
            Field instance = type.getDeclaredField("INSTANCE");
            if (Modifier.isStatic(instance.getModifiers()) && type.isAssignableFrom(instance.getType())) {
                instance.setAccessible(true);
                return instance.get(null);
            }
        } catch (NoSuchFieldException ignored) {
        } catch (IllegalAccessException exception) {
            throw new IllegalArgumentException("Unable to access INSTANCE of " + type.getName(), exception);
        }
        try {
            Constructor<?> constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            return constructor.newInstance();
        } catch (ReflectiveOperationException exception) {
            throw new IllegalArgumentException(type.getName()
                    + " must declare a static INSTANCE field or a no-argument constructor", exception);
        }
    }
}
