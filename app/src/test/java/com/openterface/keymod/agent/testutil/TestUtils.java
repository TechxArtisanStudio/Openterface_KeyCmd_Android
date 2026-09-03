package com.openterface.keymod.agent.testutil;

import java.lang.reflect.Field;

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
}
