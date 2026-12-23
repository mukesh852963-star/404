# Proguard rules for 404 app

# Keep R class
-keep class **.R
-keep class **.R$* { <fields>; }

# Keep AccessibilityService
-keep class com.example.app404.BookingAccessibilityService { *; }

# Keep Room entities and DAO
-keep class com.example.app404.BookingLogEntity { *; }
-keep class com.example.app404.BookingDao { *; }

# Keep model classes used by Room
-keepnames class androidx.room.** { *; }

# Preserve ViewBinding generated classes
-keep class com.example.app404.databinding.** { *; }
