package io.github.emuggie.konfig;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.lang.reflect.Method;

final class KonfigRegistry {

    private final Map<Class<?>, Map<String, Registration>> registrations = new HashMap<>();

    synchronized void register(Class<?> specClass) throws IOException, ReflectiveOperationException {
        registrationsOf(specClass);
    }

    synchronized Registration find(Class<?> specClass, String methodName)
            throws IOException, ReflectiveOperationException {
        Objects.requireNonNull(methodName, "methodName");
        Registration registration = registrationsOf(specClass).get(methodName);
        if (registration == null) {
            throw new IllegalArgumentException(
                    specClass.getName() + " has no Konfig.ValueObject method named '" + methodName + "'");
        }
        return registration;
    }

    synchronized Registration registerGenerated(
            Class<?> specClass,
            String methodName,
            Class<?> targetClass,
            Konfig.ValueObject<?> valueObject,
            boolean checkCompatibility)
            throws IOException, ReflectiveOperationException {
        Objects.requireNonNull(specClass, "specClass");
        Objects.requireNonNull(methodName, "methodName");
        Objects.requireNonNull(targetClass, "targetClass");
        Objects.requireNonNull(valueObject, "valueObject");
        Method method = verifyGeneratedSpecMethod(specClass, methodName);

        Map<String, Registration> specRegistrations = registrations.computeIfAbsent(
                specClass, ignored -> new LinkedHashMap<>());
        Registration existing = specRegistrations.get(methodName);
        if (existing != null) {
            if (!existing.targetClass().equals(targetClass)) {
                throw new IllegalArgumentException(specClass.getName() + "#" + methodName + " targets "
                        + existing.targetClass().getName() + ", not " + targetClass.getName());
            }
            return existing;
        }

        if (checkCompatibility && !valueObject.templatePaths().isEmpty()) {
            TemplateCompatibilityChecker.verify(
                    targetClass, valueObject.loadTemplateSchema(specClass.getClassLoader()), valueObject.engine());
        }
        String modelClassName = KonfigSpecs.modelClassName(specClass, method, valueObject);
        Registration registration = new Registration(targetClass, valueObject.verifiedFor(targetClass, modelClassName));
        specRegistrations.put(methodName, registration);
        return registration;
    }

    synchronized void clear() {
        registrations.clear();
    }

    private Map<String, Registration> registrationsOf(Class<?> specClass)
            throws IOException, ReflectiveOperationException {
        Objects.requireNonNull(specClass, "specClass");
        Map<String, Registration> verified = registrations.computeIfAbsent(
                specClass, ignored -> new LinkedHashMap<>());
        for (KonfigSpecs.Entry entry : KonfigSpecs.inspect(specClass)) {
            verified.putIfAbsent(entry.method().getName(), verify(entry));
        }
        return verified;
    }

    private static Method verifyGeneratedSpecMethod(Class<?> specClass, String methodName)
            throws ReflectiveOperationException {
        if (!KonfigSpecs.isSpecClass(specClass)) {
            throw new IllegalArgumentException(specClass.getName() + " is not annotated with @Konfig.Configuration");
        }
        Method method = specClass.getDeclaredMethod(methodName);
        boolean configuration = specClass.isAnnotationPresent(Konfig.Configuration.class)
                || method.isAnnotationPresent(Konfig.Configuration.class);
        if (!configuration || !Konfig.ValueObject.class.isAssignableFrom(method.getReturnType())) {
            throw new IllegalArgumentException(
                    specClass.getName() + "#" + methodName + " is not a Konfig configuration method");
        }
        return method;
    }

    private static Registration verify(KonfigSpecs.Entry entry) throws IOException {
        Class<?> targetClass;
        try {
            targetClass = entry.resolveTargetClass();
        } catch (ClassNotFoundException exception) {
            throw new IllegalStateException("Target class " + entry.targetClassName() + " for " + describe(entry)
                    + " is not on the classpath", exception);
        }
        if (entry.declaredType() != null && !entry.data().templatePaths().isEmpty()) {
            TemplateCompatibilityChecker.verify(
                    targetClass,
                    entry.data().loadTemplateSchema(entry.specClass().getClassLoader()),
                    entry.data().engine());
        }
        return new Registration(targetClass, entry.data().verifiedFor(
                targetClass, entry.declaredType() == null ? entry.targetClassName() : null));
    }

    private static String describe(KonfigSpecs.Entry entry) {
        return entry.specClass().getName() + "#" + entry.method().getName();
    }

    record Registration(Class<?> targetClass, Konfig.ValueObject<?> valueObject) {
    }
}
