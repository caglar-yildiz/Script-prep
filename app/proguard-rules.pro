# R8 rules for release builds. Android, Firebase, Play Billing, ML Kit and AndroidX bring their own
# rules; these cover the libraries that are reached by name.

# sherpa-onnx (on-device AI voice): its native code reads these classes' fields and calls their
# methods by name through JNI, so they must keep their names and members.
-keep class com.k2fsa.sherpa.onnx.** { *; }

# pdfbox-android reads fonts and resources by name, and refers to optional JPEG 2000 support
# that the app does not bundle.
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-dontwarn javax.annotation.**

# Keep line numbers in crash reports (Crashlytics uploads the mapping file to undo the renaming).
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile
