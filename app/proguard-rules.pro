# Keep all libsu RootService subclasses instantiated via reflection in uid=0 app_process
-keep class * extends com.topjohnwu.superuser.ipc.RootService { *; }

# Keep libsu IPC and internal RootServerMain/Binder reflection entry points under R8 full mode
-keep class com.topjohnwu.superuser.ipc.** { *; }
-keep class com.topjohnwu.superuser.internal.** { *; }

# Keep AIDL generated interface, Binder stubs, and proxies for IRootCleanerService
-keep interface com.cleaner.root.IRootCleanerService { *; }
-keep class com.cleaner.root.IRootCleanerService$** { *; }

# Keep Parcelable IPC models and their CREATOR fields
-keep class com.cleaner.root.RootEnvInfo { *; }
-keepclassmembers class com.cleaner.root.RootEnvInfo {
    public static final android.os.Parcelable$Creator CREATOR;
}
