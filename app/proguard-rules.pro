# Keep all libsu RootService subclasses instantiated via reflection in uid=0 app_process
-keep class * extends com.topjohnwu.superuser.ipc.RootService { *; }

# Keep libsu reflection and Binder/IPC entry points under R8 full mode
-keep class com.topjohnwu.superuser.** { *; }

# Keep AIDL generated Binder stubs and proxies for IRootCleanerService
-keep class com.cleaner.root.IRootCleanerService$** { *; }

# Keep Parcelable IPC models and their CREATOR fields
-keep class com.cleaner.root.RootEnvInfo { *; }
-keepclassmembers class com.cleaner.root.RootEnvInfo {
    public static final android.os.Parcelable$Creator CREATOR;
}
