# Keep standard rules

# ChaN FatFs JNI bridge & disk I/O callbacks
-keep class com.cardpick.app.data.FatFsNativeBridge {
    native <methods>;
}
-keep interface com.cardpick.app.data.FatFsDiskCallbacks { *; }
-keep class * implements com.cardpick.app.data.FatFsDiskCallbacks { *; }
-keep interface com.cardpick.app.data.FatFsStreamCopyCallback { *; }
-keep class * implements com.cardpick.app.data.FatFsStreamCopyCallback { *; }

-dontwarn org.checkerframework.**
-dontwarn com.google.errorprone.**
-dontwarn javax.annotation.**
# Please add these rules to your existing keep rules in order to suppress warnings.
# This is generated automatically by the Android Gradle plugin.
-dontwarn javax.lang.model.SourceVersion
-dontwarn javax.lang.model.element.Element
-dontwarn javax.lang.model.element.ElementKind
-dontwarn javax.lang.model.element.Modifier
-dontwarn javax.lang.model.type.TypeMirror
-dontwarn javax.lang.model.type.TypeVisitor
-dontwarn javax.lang.model.util.SimpleTypeVisitor8