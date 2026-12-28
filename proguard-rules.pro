# 應用管家 TV — R8 規則
# 這個 App 全部靠 Framework API，沒有反射載入自己的類別，
# 所以只要保住自己的包就夠；其餘交給 R8 依實際引用收窄（Kotlin stdlib 會由 2.26 MB 縮到幾十 KB）。
-keep class com.doubao.tvappmanager.** { *; }

# 避免 R8 對 Framework 介面報 missing class 警告
-dontwarn android.**
-dontwarn java.**
-dontwarn kotlin.**
