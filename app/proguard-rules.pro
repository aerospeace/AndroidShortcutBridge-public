# kotlinx.serialization keeps generated serializers via its bundled consumer rules.
# The persisted model classes must keep their serial names stable.
-keep,includedescriptorclasses class com.shortcutbridge.data.**$$serializer { *; }
-keepclassmembers class com.shortcutbridge.data.** {
    *** Companion;
}
