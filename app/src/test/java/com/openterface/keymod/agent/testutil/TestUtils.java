package com.openterface.keymod.agent.testutil;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Common test utilities for Agent module tests.
 */
public class TestUtils {

    /**
     * Reset a singleton instance to null using reflection.
     * <p>
     * Useful for testing singleton classes in isolation.
     * </p>
     *
     * @param clazz     the singleton class
     * @param fieldName the name of the static instance field (usually "instance")
     * @throws Exception if reflection fails
     */
    public static void resetSingleton(Class<?> clazz, String fieldName) throws Exception {
        Field field = clazz.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(null, null);
    }

    /**
     * Reset a singleton instance field named "instance".
     *
     * @param clazz the singleton class
     * @throws Exception if reflection fails
     */
    public static void resetSingleton(Class<?> clazz) throws Exception {
        resetSingleton(clazz, "instance");
    }

    /**
     * Allocate an instance of {@code clazz} without calling its constructor,
     * using {@code sun.misc.Unsafe.allocateInstance}.
     * <p>
     * Useful when the real constructor has side effects that cannot run in tests
     * (e.g. AndroidKeyStore-backed EncryptedSharedPreferences).
     * </p>
     *
     * @param clazz the class to instantiate
     * @return a new instance with all fields uninitialized
     * @throws Exception if reflection or Unsafe fails
     */
    @SuppressWarnings("unchecked")
    public static <T> T allocateInstance(Class<T> clazz) throws Exception {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field theUnsafeField = unsafeClass.getDeclaredField("theUnsafe");
        theUnsafeField.setAccessible(true);
        Object unsafe = theUnsafeField.get(null);
        Method allocateInstanceMethod = unsafeClass.getMethod("allocateInstance", Class.class);
        return (T) allocateInstanceMethod.invoke(unsafe, clazz);
    }

    /**
     * Get a field value from a target object by name, bypassing access checks.
     * <p>
     * If {@code target} is a {@link Class}, treats it as a static field on that class.
     * Otherwise, treats {@code target} as an instance.
     * </p>
     *
     * @param target    the object (or Class for static fields)
     * @param fieldName the field name
     * @return the field value
     * @throws Exception if the field cannot be found or read
     */
    @SuppressWarnings("unchecked")
    public static <T> T getField(Object target, String fieldName) throws Exception {
        Class<?> holder = (target instanceof Class<?>) ? (Class<?>) target : target.getClass();
        Field field = holder.getDeclaredField(fieldName);
        field.setAccessible(true);
        return (T) field.get(target);
    }

    /**
     * Set a field on a target object by name, bypassing access checks.
     * Handles {@code final} fields by stripping the {@code FINAL} modifier first.
     * <p>
     * If {@code target} is a {@link Class}, treats it as a static field on that class.
     * Otherwise, treats {@code target} as an instance.
     * </p>
     *
     * @param target    the object (or Class for static fields)
     * @param fieldName the field name
     * @param value     the value to set
     * @throws Exception if the field cannot be found or set
     */
    public static void setField(Object target, String fieldName, Object value) throws Exception {
        Class<?> holder = (target instanceof Class<?>) ? (Class<?>) target : target.getClass();
        Field field = holder.getDeclaredField(fieldName);
        field.setAccessible(true);
        // Strip FINAL modifier so we can set final fields (e.g. prefs in AIKeyManager)
        try {
            Field modifiersField = Field.class.getDeclaredField("modifiers");
            modifiersField.setAccessible(true);
            modifiersField.setInt(field, field.getModifiers() & ~Modifier.FINAL);
        } catch (Exception ignored) {
            // JDK 17+ no longer exposes Field.modifiers — setField may still work for non-final
        }
        field.set(target, value);
    }
}
