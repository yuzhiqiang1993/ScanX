# Keep Parcelable models and public enums
-keep class com.yzq.scanx.core.model.** { *; }
-keep class com.yzq.scanx.core.decoder.BarcodeDecoderFactory { *; }
-keep class * implements com.yzq.scanx.core.decoder.BarcodeDecoderFactory {
    public <init>();
}
