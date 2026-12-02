package io.github.magicsleeve.konfig;

import io.github.magicsleeve.konfig.deserializer.InheritDeserializer;
import io.github.magicsleeve.konfig.deserializer.JsonDeserializer;
import io.github.magicsleeve.konfig.deserializer.PropertiesDeserializer;
import io.github.magicsleeve.konfig.deserializer.SystemEnvDeserializer;
import io.github.magicsleeve.konfig.deserializer.TomlDeserializer;
import io.github.magicsleeve.konfig.deserializer.XmlDeserializer;
import io.github.magicsleeve.konfig.deserializer.YamlDeserializer;
import io.github.magicsleeve.konfig.locator.InheritLocator;
import io.github.magicsleeve.konfig.locator.JsonLocator;
import io.github.magicsleeve.konfig.locator.PropertiesLocator;
import io.github.magicsleeve.konfig.locator.TomlLocator;
import io.github.magicsleeve.konfig.locator.XmlLocator;
import io.github.magicsleeve.konfig.locator.YamlLocator;
import java.io.IOException;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Objects;

public final class Konfig {

    private Konfig() {
    }

    public static final KonfigSettings Settings = new KonfigSettings();

    private static final KonfigRegistry REGISTRY = new KonfigRegistry();

    public static <T> KonfigLoader.Builder<T> builder() {
        return KonfigLoader.builder();
    }

    public static <T> KonfigLoader.Builder<T> builder(Class<T> targetType) {
        return KonfigLoader.builder(targetType);
    }

    public static void register(Class<?>... specClasses) throws IOException, ReflectiveOperationException {
        for (Class<?> specClass : Objects.requireNonNull(specClasses, "specClasses")) {
            REGISTRY.register(specClass);
        }
    }

    public static <T> KonfigLoader<T> getLoader(Class<?> specClass, String methodName, Class<T> targetType)
            throws IOException, ReflectiveOperationException {
        Objects.requireNonNull(targetType, "targetType");
        KonfigRegistry.Registration registration = REGISTRY.find(specClass, methodName);
        if (!registration.targetClass().equals(targetType)) {
            throw new IllegalArgumentException(specClass.getName() + "#" + methodName + " targets "
                    + registration.targetClass().getName() + ", not " + targetType.getName());
        }
        @SuppressWarnings("unchecked")
        KonfigLoader<T> loader = (KonfigLoader<T>) registration.loader();
        return loader;
    }

    public static <T> KonfigLoader<T> getLoader(
            Class<?> specClass,
            String methodName,
            Class<T> targetType,
            KonfigLoader<?> configuredLoader,
            boolean checkCompatibility)
            throws IOException, ReflectiveOperationException {
        Objects.requireNonNull(targetType, "targetType");
        KonfigRegistry.Registration registration = REGISTRY.registerGenerated(
                specClass, methodName, targetType, configuredLoader, checkCompatibility);
        @SuppressWarnings("unchecked")
        KonfigLoader<T> loader = (KonfigLoader<T>) registration.loader();
        return loader;
    }

    static void clearRegistry() {
        REGISTRY.clear();
    }

    static ClassLoader defaultClassLoader() {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        return loader == null ? Konfig.class.getClassLoader() : loader;
    }


    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.TYPE, ElementType.METHOD})
    public @interface Configuration {
        String basePackage() default "";
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
    public @interface Json {
        String name() default "";

        boolean relative() default true;

        Class<? extends JsonLocator> locator() default InheritLocator.class;

        Class<? extends JsonDeserializer<?>> deserializer() default InheritDeserializer.class;
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
    public @interface Yaml {
        String name() default "";

        boolean relative() default true;

        Class<? extends YamlLocator> locator() default InheritLocator.class;

        Class<? extends YamlDeserializer<?>> deserializer() default InheritDeserializer.class;
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
    public @interface Toml {
        String name() default "";

        boolean relative() default true;

        Class<? extends TomlLocator> locator() default InheritLocator.class;

        Class<? extends TomlDeserializer<?>> deserializer() default InheritDeserializer.class;
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
    public @interface Xml {
        String name() default "";

        boolean relative() default true;

        Class<? extends XmlLocator> locator() default InheritLocator.class;

        Class<? extends XmlDeserializer<?>> deserializer() default InheritDeserializer.class;
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
    public @interface Properties {
        String name() default "";

        boolean relative() default true;

        Class<? extends PropertiesLocator> locator() default InheritLocator.class;

        Class<? extends PropertiesDeserializer<?>> deserializer() default InheritDeserializer.class;
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
    public @interface SystemEnv {
        String name() default "";

        Class<? extends SystemEnvDeserializer<?>> deserializer() default InheritDeserializer.class;
    }
}
