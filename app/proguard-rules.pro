-keepattributes *Annotation*
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <methods>;
}
-keepclassmembers class com.royalassistant.core.config.** { *; }
