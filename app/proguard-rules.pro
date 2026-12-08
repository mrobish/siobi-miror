# Aturan R8 siobi miror: kode diacak, hanya sisakan yang benar-benar perlu.
# Tidak ada refleksi/JNI atas kelas aplikasi, jadi tidak ada keep menyeluruh.
-keepattributes Signature, InnerClasses, EnclosingMethod
-dontwarn org.jetbrains.annotations.**
