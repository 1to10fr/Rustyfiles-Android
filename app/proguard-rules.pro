# JNA and the UniFFI bindings are reached by reflection: keep them whole
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-keep class uniffi.** { *; }
-dontwarn java.awt.*
-dontwarn com.sun.jna.**
