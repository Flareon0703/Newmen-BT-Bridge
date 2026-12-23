# Release builds use R8 with resource shrinking. Manifest components
# (activities, services, the Application class) are kept automatically by the
# Android Gradle plugin. Rules below keep components the framework binds by name.

-keep class com.newmen.btbridge.service.BridgeAccessibilityService { *; }
-keep class com.newmen.btbridge.service.NewmenApp { *; }
