# W10.6 — release R8 / ProGuard keep rules.
#
# The app is reflection-free by design except for the libraries below,
# which need their names kept. Keep rules are intentionally narrow:
# Room entities/DAOs, WorkManager workers (instantiated by class name
# from WorkManager), kotlinx-serialization (generated serializers), and
# the FileProvider / Custom Tabs entry points the manifest references.

# Keep line numbers so release stack traces stay readable.
-keepattributes SourceFile,LineNumberTable

# Room: entities, DAOs and the database are accessed reflectively by
# Room's generated code; keep the data.local package whole.
-keep class com.shabab.rubidium.data.local.** { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

# WorkManager: workers are instantiated by fully-qualified class name.
-keep class * extends androidx.work.Worker { *; }
-keep class * extends androidx.work.CoroutineWorker { *; }
-keep class * extends androidx.work.ListenableWorker { *; }

# kotlinx-serialization: keep generated serializers and @Serializable classes.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
}
-keepclassmembers class **$$serializer { *; }
-keep class kotlinx.serialization.** { *; }

# DataStore / Preferences keys are plain fields; no rule needed.
# Compose: no keep rules needed (no reflection on app classes).
# Keep the Application subclass and the manifest-referenced receivers.
-keep class com.shabab.rubidium.RubidiumApplication { *; }
-keep class com.shabab.rubidium.data.service.BootReceiver { *; }
-keep class com.shabab.rubidium.data.service.MonitorDismissReceiver { *; }
-keep class com.shabab.rubidium.data.real.apps.ApkInstallReceiver { *; }

# W11.1 — Shizuku user service: instantiated by the Shizuku server by
# class name (UserServiceArgs) and called over Binder; the Context
# constructor is @Keep in code, but the class + Stub must survive R8
# whole. The explicit UserServiceArgs tag means the class name itself
# is not the identity — this rule is belt-and-braces only.
-keep class com.shabab.rubidium.data.power.ShizukuUserService { *; }
-keep class com.shabab.rubidium.data.power.IPrivilegedShell* { *; }
-keep class com.shabab.rubidium.data.power.ShellResult { *; }
