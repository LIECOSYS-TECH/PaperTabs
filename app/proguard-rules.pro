-keep class xyz.liecosys.papertabs.widget.PaperNoteWidgetReceiver { *; }
-keep class xyz.liecosys.papertabs.widget.PaperBoardWidgetReceiver { *; }
-keep class xyz.liecosys.papertabs.reminder.NoteReminderReceiver { *; }
-keep class xyz.liecosys.papertabs.reminder.NoteDestructReceiver { *; }
-keep class xyz.liecosys.papertabs.reminder.ReminderActionReceiver { *; }
-keep class xyz.liecosys.papertabs.reminder.ReminderBootReceiver { *; }

-dontwarn org.bouncycastle.**

-keepnames class * extends androidx.glance.appwidget.GlanceAppWidget
-keep class * extends androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
-keep class * extends androidx.work.InputMerger {
    public <init>();
}
