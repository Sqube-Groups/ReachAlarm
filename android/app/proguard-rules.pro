# Everyday log lines stay out of the published app. Warnings and errors remain.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
