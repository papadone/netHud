package android.os;
// Обращение к Android во время JVM-тестов должно немедленно завершиться ошибкой.
public final class SystemClock {
    public static long elapsedRealtime() { throw new AssertionError("Android SystemClock недоступен в JVM-проверке"); }
}
