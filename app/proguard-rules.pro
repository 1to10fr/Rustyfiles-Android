# keep JNA and the UniFFI bindings if you turn minification on
-keep class com.sun.jna.** { *; }
-keep class uniffi.** { *; }
-dontwarn java.awt.*
