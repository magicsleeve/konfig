package io.github.emuggie.konfig;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class KonfigSpecs {

    private KonfigSpecs() {
    }

    record Entry(
            Class<?> specClass,
            Method method,
            Konfig.ValueObject<?> data,
            Class<?> declaredType,
            String targetClassName) {

        Class<?> resolveTargetClass() throws ClassNotFoundException {
            if (declaredType != null) {
                return declaredType;
            }
            return Class.forName(targetClassName, true, specClass.getClassLoader());
        }

        Object load() throws IOException, ReflectiveOperationException {
            Class<?> target = resolveTargetClass();
            if (declaredType != null && !data.templatePaths().isEmpty()) {
                data.checkCompatibility(target);
            }
            return data.loadWithoutCompatibilityCheck(target);
        }
    }

    static List<Entry> inspect(Object specInstance) throws ReflectiveOperationException {
        Objects.requireNonNull(specInstance, "specInstance");
        return inspect(specInstance.getClass(), specInstance);
    }

    static List<Entry> inspect(Class<?> specClass) throws ReflectiveOperationException {
        Objects.requireNonNull(specClass, "specClass");
        return inspect(specClass, null);
    }

    static Object load(Object specInstance) throws IOException, ReflectiveOperationException {
        List<Entry> entries = inspect(specInstance);
        if (entries.size() != 1) {
            throw new IllegalStateException(
                    "Expected exactly 1 @Konfig method on " + specInstance.getClass().getName()
                            + ", found " + entries.size());
        }
        return entries.getFirst().load();
    }

    static Object load(Object specInstance, String methodName)
            throws IOException, ReflectiveOperationException {
        Objects.requireNonNull(methodName, "methodName");
        for (Entry entry : inspect(specInstance)) {
            if (entry.method().getName().equals(methodName)) {
                return entry.load();
            }
        }
        throw new IllegalArgumentException(
                "No Konfig.ValueObject named '" + methodName + "' on " + specInstance.getClass().getName());
    }

    static <T> T load(Object specInstance, String methodName, Class<T> expectedType)
            throws IOException, ReflectiveOperationException {
        Objects.requireNonNull(expectedType, "expectedType");
        return expectedType.cast(load(specInstance, methodName));
    }

    static Map<String, Object> loadAll(Object specInstance) throws IOException, ReflectiveOperationException {
        Map<String, Object> loaded = new LinkedHashMap<>();
        for (Entry entry : inspect(specInstance)) {
            loaded.put(entry.method().getName(), entry.load());
        }
        return loaded;
    }

    private static List<Entry> inspect(Class<?> specClass, Object instance) throws ReflectiveOperationException {
        boolean classAnnotated = specClass.isAnnotationPresent(Konfig.Configuration.class);
        List<Method> annotatedMethods = new ArrayList<>();
        List<Method> allCandidateMethods = new ArrayList<>();
        for (Method method : specClass.getDeclaredMethods()) {
            if (method.isSynthetic() || method.isBridge()) {
                continue;
            }
            if (!Konfig.ValueObject.class.isAssignableFrom(method.getReturnType())) {
                continue;
            }
            if (method.getParameterCount() != 0) {
                continue;
            }
            allCandidateMethods.add(method);
            if (method.isAnnotationPresent(Konfig.Configuration.class)) {
                annotatedMethods.add(method);
            }
        }
        if (!classAnnotated && annotatedMethods.isEmpty()) {
            throw new IllegalArgumentException(specClass.getName() + " is not annotated with @Konfig");
        }
        List<Method> targetMethods = classAnnotated ? allCandidateMethods : annotatedMethods;
        Object resolvedInstance = instance;
        List<Entry> entries = new ArrayList<>(targetMethods.size());
        for (Method method : targetMethods) {
            method.setAccessible(true);
            Object target = null;
            if (!Modifier.isStatic(method.getModifiers())) {
                if (resolvedInstance == null) {
                    resolvedInstance = instantiateSpec(specClass);
                }
                target = resolvedInstance;
            }
            Konfig.ValueObject<?> data = (Konfig.ValueObject<?>) method.invoke(target);
            if (data == null) {
                throw new IllegalStateException(
                        "Method " + specClass.getName() + "#" + method.getName() + " returned null Konfig.ValueObject");
            }
            entries.add(resolveEntry(specClass, method, data));
        }
        return entries;
    }

    static boolean isSpecClass(Class<?> type) {
        if (type.isAnnotationPresent(Konfig.Configuration.class)) {
            return true;
        }
        for (Method method : type.getDeclaredMethods()) {
            if (method.isAnnotationPresent(Konfig.Configuration.class)) {
                return true;
            }
        }
        return false;
    }

    private static Object instantiateSpec(Class<?> specClass) throws ReflectiveOperationException {
        Constructor<?> constructor = specClass.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    private static Entry resolveEntry(Class<?> specClass, Method method, Konfig.ValueObject<?> data) {
        Class<?> declaredType = extractDeclaredType(method.getGenericReturnType(), data);
        if (declaredType != null) {
            return new Entry(specClass, method, data, declaredType, declaredType.getName());
        }
        return new Entry(specClass, method, data, null, modelClassName(specClass, method, data));
    }

    static String modelClassName(Class<?> specClass, Method method, Konfig.ValueObject<?> data) {
        String packageName = basePackage(specClass, method);
        String className = data.className().orElseGet(() -> toPascalCase(method.getName()));
        return packageName.isEmpty() ? className : packageName + "." + className;
    }

    static String basePackage(Class<?> specClass, Method method) {
        Konfig.Configuration methodConfiguration = method.getAnnotation(Konfig.Configuration.class);
        if (methodConfiguration != null && !methodConfiguration.basePackage().isBlank()) {
            return methodConfiguration.basePackage().trim();
        }
        return basePackage(specClass);
    }

    static String basePackage(Class<?> specClass) {
        Konfig.Configuration classConfiguration = specClass.getAnnotation(Konfig.Configuration.class);
        if (classConfiguration != null && !classConfiguration.basePackage().isBlank()) {
            return classConfiguration.basePackage().trim();
        }
        String specPackage = specClass.getPackageName();
        return specPackage.isEmpty() ? "konfig" : specPackage + ".konfig";
    }

    private static Class<?> extractDeclaredType(Type returnType, Konfig.ValueObject<?> data) {
        if (returnType instanceof ParameterizedType parameterizedType) {
            Type[] arguments = parameterizedType.getActualTypeArguments();
            if (arguments.length == 1) {
                Type arg = arguments[0];
                Class<?> raw = null;
                if (arg instanceof Class<?> clazz) {
                    raw = clazz;
                } else if (arg instanceof ParameterizedType nested && nested.getRawType() instanceof Class<?> clazz) {
                    raw = clazz;
                }
                if (raw != null && raw != Object.class && !Map.class.isAssignableFrom(raw)) {
                    return raw;
                }
            }
        }
        return data.targetType()
                .filter(type -> type != Object.class && !Map.class.isAssignableFrom(type))
                .orElse(null);
    }

    static String toPascalCase(String methodName) {
        if (methodName == null || methodName.isEmpty()) {
            return methodName;
        }
        StringBuilder result = new StringBuilder(methodName.length());
        boolean capitalizeNext = true;
        for (int i = 0; i < methodName.length(); i++) {
            char ch = methodName.charAt(i);
            if (ch == '_' || ch == '-') {
                capitalizeNext = true;
            } else if (capitalizeNext) {
                result.append(Character.toUpperCase(ch));
                capitalizeNext = false;
            } else {
                result.append(ch);
            }
        }
        return result.toString();
    }
}
