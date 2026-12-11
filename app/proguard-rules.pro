# Keep CryptoProvider SPI implementations discovered via ServiceLoader.
-keep class * implements com.kunzisoft.encrypt.CryptoProvider { <init>(); }
