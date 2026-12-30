// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.security.MessageDigest;

/** Shared assertions, reflection, Unsafe allocation, and SHA-256 helpers for offline contract suites. */
public final class ContractSupport {

    private static final sun.misc.Unsafe UNSAFE;
    private static int checks;

    static {
        try {
            Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            UNSAFE = (sun.misc.Unsafe) f.get(null);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private ContractSupport() {}

    public static void require(boolean condition, String message) {
        check(condition, message);
    }

    public static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }

    public static int checks() {
        return checks;
    }

    public static void recordCheck() {
        checks++;
    }

    public static void resetChecks() {
        checks = 0;
    }

    public static sun.misc.Unsafe unsafe() {
        return UNSAFE;
    }

    @SuppressWarnings("unchecked")
    public static <T> T allocate(Class<T> type) {
        try {
            return (T) UNSAFE.allocateInstance(type);
        } catch (InstantiationException e) {
            throw new IllegalStateException("Failed to allocate " + type.getName(), e);
        }
    }

    public static Field field(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(type.getName() + "#" + name);
    }

    public static Object get(Object target, String name) throws Exception {
        Class<?> type = target instanceof Class ? (Class<?>) target : target.getClass();
        return field(type, name).get(target instanceof Class ? null : target);
    }

    public static Object get(Class<?> type, Object target, String name) throws Exception {
        return field(type, name).get(target);
    }

    public static void set(Object target, String name, Object value) throws Exception {
        Class<?> type = target instanceof Class ? (Class<?>) target : target.getClass();
        field(type, name).set(target instanceof Class ? null : target, value);
    }

    public static void set(Class<?> type, Object target, String name, Object value) throws Exception {
        field(type, name).set(target, value);
    }

    public static Method method(Class<?> type, String name, Class<?>... params) throws NoSuchMethodException {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {}
        }
        throw new NoSuchMethodException(type.getName() + "#" + name);
    }

    public static Object invoke(Object target, String name, Class<?>[] params, Object... args) throws Exception {
        Class<?> type = target instanceof Class ? (Class<?>) target : target.getClass();
        return method(type, name, params).invoke(target instanceof Class ? null : target, args);
    }

    public static Object invoke(Class<?> type, Object target, String name, Class<?>[] params, Object... args)
        throws Exception {
        return method(type, name, params).invoke(target, args);
    }

    public static <T> T construct(Class<T> type, Class<?>[] params, Object... args) throws Exception {
        Constructor<T> constructor = type.getDeclaredConstructor(params);
        constructor.setAccessible(true);
        return constructor.newInstance(args);
    }

    public static Class<?> nested(Class<?> owner, String name) {
        try {
            return Class.forName(owner.getName() + "$" + name);
        } catch (ClassNotFoundException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    public static Throwable unwrap(Throwable t) {
        while (t instanceof InvocationTargetException && t.getCause() != null) t = t.getCause();
        return t;
    }

    public static byte[] sha256Bytes(byte[] bytes) throws Exception {
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes);
    }

    public static String sha256(byte[] bytes) throws Exception {
        return hex(sha256Bytes(bytes));
    }

    public static String sha256(InputStream input) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[8192];
        for (int n; (n = input.read(buffer)) >= 0;) digest.update(buffer, 0, n);
        return hex(digest.digest());
    }

    public static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) out.append(String.format("%02x", b & 0xff));
        return out.toString();
    }

    @FunctionalInterface
    public interface ThrowingRunnable {

        void run() throws Exception;
    }

    public static void rejected(ThrowingRunnable action, String message) {
        try {
            action.run();
        } catch (IllegalArgumentException | IllegalStateException expected) {
            checks++;
            return;
        } catch (Exception unexpected) {
            throw new AssertionError(message + " (unexpected " + unexpected + ")", unexpected);
        }
        throw new AssertionError(message);
    }

    public static boolean enterNativeBootstrap(Class<?> owner, String[] args) throws Exception {
        Class<?> bootstrap = Class.forName("com.miaokatze.gtsr.compat.gtnl.GtnlNativeBootstrap");
        return (Boolean) invoke(
            bootstrap,
            null,
            "enter",
            new Class<?>[] { String.class, String[].class },
            owner.getName(),
            args);
    }

    public static void withActiveMod(String modId, String name, ThrowingRunnable action) throws Exception {
        Object controller = get(
            cpw.mods.fml.common.Loader.class,
            cpw.mods.fml.common.Loader.instance(),
            "modController");
        Field active = field(cpw.mods.fml.common.LoadController.class, "activeContainer");
        Object previous = active.get(controller);
        cpw.mods.fml.common.ModMetadata metadata = new cpw.mods.fml.common.ModMetadata();
        metadata.modId = modId;
        metadata.name = name;
        active.set(controller, new cpw.mods.fml.common.DummyModContainer(metadata));
        try {
            action.run();
        } finally {
            active.set(controller, previous);
        }
    }

    public static void withLoaderState(cpw.mods.fml.common.LoaderState state, ThrowingRunnable action)
        throws Exception {
        cpw.mods.fml.common.Loader loader = cpw.mods.fml.common.Loader.instance();
        Field controllerField = field(cpw.mods.fml.common.Loader.class, "modController");
        Object previousController = controllerField.get(loader);
        cpw.mods.fml.common.LoadController controller = new cpw.mods.fml.common.LoadController(loader);
        set(cpw.mods.fml.common.LoadController.class, controller, "state", state);
        controllerField.set(loader, controller);
        try {
            action.run();
        } finally {
            controllerField.set(loader, previousController);
        }
    }
}
