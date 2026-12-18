-keep class xyz.liecosys.papertabs.data.local.** { *; }
-keep class xyz.liecosys.papertabs.data.security.** { *; }
-keep class xyz.liecosys.papertabs.widget.** { *; }

-keep class * extends androidx.room.RoomDatabase {
    void <init>();
}
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.work.InputMerger {
    public <init>();
}
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver { *; }

-dontwarn org.bouncycastle.**
-keep class org.bouncycastle.crypto.** { *; }

-keep class xyz.liecosys.papertabs.reminder.** { *; }

-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}

-keep class xyz.liecosys.papertabs.quickcapture.** { *; }
