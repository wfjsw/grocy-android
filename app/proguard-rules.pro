# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# For using GSON @Expose annotation
-keepattributes *Annotation*

# Gson specific classes
-dontwarn sun.misc.**
#-keep class com.google.gson.stream.** { *; }

# Application classes that will be serialized/deserialized over Gson
-keep class com.google.gson.examples.android.model.** { <fields>; }

# Prevent proguard from stripping interface information from TypeAdapter, TypeAdapterFactory,
# JsonSerializer, JsonDeserializer instances (so they can be used in @JsonAdapter)
-keep class * extends com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# Prevent R8 from leaving Data object members always null
-keepclassmembers,allowobfuscation class * {
  @com.google.gson.annotations.SerializedName <fields>;
}

# Retain generic signatures of TypeToken and its subclasses with R8 version 3.0 and higher.
-keep,allowobfuscation,allowshrinking class com.google.gson.reflect.TypeToken
-keep,allowobfuscation,allowshrinking class * extends com.google.gson.reflect.TypeToken

-keep,allowobfuscation interface com.google.gson.annotations.SerializedName
-keepattributes InnerClasses,EnclosingMethod,Signature,SourceFile,LineNumberTable

# For enumeration classes, see http://proguard.sourceforge.net/manual/examples.html#enumerations
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

-keep class * implements android.os.Parcelable {
  public static final android.os.Parcelable$Creator *;
}

# For Glide library
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep class * extends com.bumptech.glide.module.AppGlideModule {
 <init>(...);
}
-keep public enum com.bumptech.glide.load.ImageHeaderParser$** {
  **[] $VALUES;
  public *;
}
-keep class com.bumptech.glide.load.data.ParcelFileDescriptorRewinder$InternalRewinder {
  *** rewind();
}

# This was generated automatically by the Android Gradle plugin to hide warnings
# Only has effected these pre-KitKat two compatibility classes
-dontwarn com.android.org.conscrypt.SSLParametersImpl
-dontwarn org.apache.harmony.xnet.provider.jsse.SSLParametersImpl

# Calendar view uses an optional Compose annotation without a runtime dependency.
-dontwarn androidx.compose.runtime.Immutable

# Optional vendor device backends, selected by the SDK on their corresponding models.
-dontwarn com.barcode.barcode.BarcodeUtility
-dontwarn com.barcode.barcode.BarcodeUtility$ModuleType
-dontwarn com.panling.deviceapi.DeviceAPI

# Keep SDK callbacks and reflection-based JNI entry points when shrinking the release.
-keep class com.pda.scanner.ScanReader { *; }
-keep class com.pda.scanner.Scanner { *; }
-keepclassmembers class com.hopeland.pda.scanner.** {
    public void startScan();
    public void stopScan();
}
-keep class com.port.Adapt { *; }
-keep class com.port.KerHandler { *; }
-keep class com.port.KeyManager { *; }
-keepclassmembers class com.port.KeyManager { private com.port.KerHandler handler; }
-keep class com.pda.rfid.IAsynchronousMessage { *; }
-keep class com.pda.rfid.EPCModel { *; }
-keep class com.pda.rfid.hf.HFReader { *; }
-keep class com.pda.rfid.uhf.UHFReader { *; }
-keep class com.pda.rfid.uhf.UHF { *; }
-keep class com.pda.rfid.uhf.UHFConifg { *; }
-keep class com.pda.rfid.uhf.Tag6C { *; }
-keep class com.zebra.adc.decoder1.** { *; }
-keep class com.hopeland.port.hyh830.HYH830KeyManager { *; }
-keep class com.pda.rfid.hf.HF { *; }
-keep class xyz.zedler.patrick.grocy.util.ZkvcScannerUtil { *; }
-keepclasseswithmembernames class * { native <methods>; }

# The SoftEngine JNI entry points and callbacks are resolved by the vendor library.
-keep class com.dawn.decoderapijni.** { *; }
-keep class com.barcode.** { *; }
-keep class com.hopeland.pda.scanner.** { *; }
-keep class com.pda.rfid.** { *; }

# The ZKVC decoder reads device properties through this hidden Android API.
-dontwarn android.os.SystemProperties
