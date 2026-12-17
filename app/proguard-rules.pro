# The app parses API responses using org.json and has no reflection-based models.
-dontwarn okhttp3.**
-dontwarn okio.**

# Room 2.6.1 (pulled in by WorkManager 2.10.1) keeps RoomDatabase subclasses
# without their constructors; AGP 9 / R8 full mode strips WorkDatabase_Impl.<init>().
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
