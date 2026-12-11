// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Shared reflection helpers (including MCP/SRG alias resolution) for TestLab fixtures and probes. */
final class TestLabReflect {

    private TestLabReflect() {}

    static Throwable unwrap(Throwable value) {
        while (value instanceof InvocationTargetException && value.getCause() != null) value = value.getCause();
        return value;
    }

    static Class<?> type(String name) throws Exception {
        return Class.forName(name);
    }

    static Field findField(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(type.getName() + "#" + name);
    }

    static Field findField(Object owner, String name) throws NoSuchFieldException {
        return findField(owner instanceof Class ? (Class<?>) owner : owner.getClass(), name);
    }

    static Object field(Object target, String aliases) throws ReflectiveOperationException {
        Class<?> root = target instanceof Class ? (Class<?>) target : target.getClass();
        Object receiver = target instanceof Class ? null : target;
        for (String name : aliases.split("\\|")) {
            for (Class<?> c = root; c != null; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(receiver);
                } catch (NoSuchFieldException ignored) {}
            }
        }
        throw new NoSuchFieldException(aliases);
    }

    static void set(Object target, String aliases, Object value) throws ReflectiveOperationException {
        Class<?> root = target instanceof Class ? (Class<?>) target : target.getClass();
        Object receiver = target instanceof Class ? null : target;
        for (String name : aliases.split("\\|")) {
            for (Class<?> c = root; c != null; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    f.set(receiver, value);
                    return;
                } catch (NoSuchFieldException ignored) {}
            }
        }
        throw new NoSuchFieldException(aliases);
    }

    static Method method(Class<?> type, String name, Class<?>... params) throws NoSuchMethodException {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {}
        }
        throw new NoSuchMethodException(type.getName() + "#" + name);
    }

    static Method method(Object owner, String name, Class<?>... params) throws NoSuchMethodException {
        return method(owner instanceof Class ? (Class<?>) owner : owner.getClass(), name, params);
    }

    static Object invoke(Object target, String name, Class<?>[] types, Object... args) throws Exception {
        Class<?> root = target instanceof Class ? (Class<?>) target : target.getClass();
        return method(root, name, types).invoke(target instanceof Class ? null : target, args);
    }

    static Object call(Object target, String aliases, Object... args) throws Exception {
        Class<?> root = target instanceof Class ? (Class<?>) target : target.getClass();
        for (Class<?> c = root; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                for (String name : aliases.split("\\|")) {
                    if (!m.getName()
                        .equals(name) || m.getParameterTypes().length != args.length) continue;
                    Class<?>[] ts = m.getParameterTypes();
                    Object[] converted = args.clone();
                    boolean fits = true;
                    for (int i = 0; i < ts.length; i++) {
                        Object a = args[i];
                        if (a == null) {
                            if (ts[i].isPrimitive()) fits = false;
                        } else if (ts[i].isPrimitive() && a instanceof Number) {
                            Number n = (Number) a;
                            if (ts[i] == long.class) converted[i] = n.longValue();
                            else if (ts[i] == int.class) converted[i] = n.intValue();
                            else if (ts[i] == float.class) converted[i] = n.floatValue();
                            else if (ts[i] == double.class) converted[i] = n.doubleValue();
                            else if (ts[i] == short.class) converted[i] = n.shortValue();
                            else if (ts[i] == byte.class) converted[i] = n.byteValue();
                            else fits = false;
                        } else if (ts[i] == boolean.class && a instanceof Boolean) {} else
                            if (!ts[i].isInstance(a)) fits = false;
                    }
                    if (!fits) continue;
                    m.setAccessible(true);
                    return m.invoke(target instanceof Class ? null : target, converted);
                }
            }
        }
        throw new NoSuchMethodException(aliases + " on " + root);
    }

    static Object getUnchecked(Object target, String name) {
        try {
            return field(target, name);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot inspect field " + name, failure);
        }
    }

    static Field findFieldUnchecked(Class<?> owner, String name) {
        try {
            return findField(owner, name);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
