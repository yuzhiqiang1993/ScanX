# Keep Parcelable models and public enums
-keep class com.yzq.zxing.core.model.** { *; }
-keep class com.yzq.zxing.core.decoder.BarcodeDecoderFactory { *; }
-keep class * implements com.yzq.zxing.core.decoder.BarcodeDecoderFactory {
    public <init>();
}
