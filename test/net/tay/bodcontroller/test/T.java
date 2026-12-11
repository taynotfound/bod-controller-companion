package net.tay.bodcontroller.test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Minimal test harness (no JUnit download needed): every public static void test*() is a test. */
public final class T {
    private T() {
    }

    public static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void eq(double expected, double actual, double tolerance, String message) {
        if (Double.isNaN(actual) || Math.abs(expected - actual) > tolerance) {
            throw new AssertionError(message + ": expected " + expected + " but was " + actual);
        }
    }

    public static void eq(Object expected, Object actual, String message) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + ": expected " + expected + " but was " + actual);
        }
    }

    /** Runs the given classes and returns the number of failures. */
    public static int run(Class<?>... classes) {
        int passed = 0;
        int failed = 0;
        for (Class<?> cls : classes) {
            for (Method m : cls.getDeclaredMethods()) {
                if (!m.getName().startsWith("test") || !Modifier.isStatic(m.getModifiers())
                        || m.getParameterCount() != 0) {
                    continue;
                }
                String name = cls.getSimpleName() + "." + m.getName();
                try {
                    m.invoke(null);
                    passed++;
                    System.out.println("  PASS  " + name);
                } catch (InvocationTargetException e) {
                    failed++;
                    Throwable cause = e.getCause();
                    System.out.println("  FAIL  " + name + "\n        " + cause);
                } catch (Throwable e) {
                    failed++;
                    System.out.println("  FAIL  " + name + "\n        " + e);
                }
            }
        }
        System.out.println(passed + " passed, " + failed + " failed");
        return failed;
    }
}
