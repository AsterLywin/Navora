# Navora ProGuard/R8 rules.
#
# Audit (2027-01-01): the app code uses no Class.forName, no
# reflective member lookup and no reflection-based serialization
# library (JSON is hand-written JSONObject/manual codecs), so no
# broad keeps are needed. Room generates its *_Impl classes at
# compile time and Media3/Room/Compose ship their own consumer
# rules in their AARs (verified in the cached AARs: Room keeps
# `class * extends RoomDatabase`, which covers the generated
# NavoraDatabase_Impl name+constructor its reflective lookup
# needs; Media3 keeps its reflective renderer constructors).
# Nothing is duplicated here for them.
# The only name-sensitive surface in our own code is enums
# persisted by name (database columns, settings, backup files,
# network-source definitions: e.g. TrackSource, PlaylistKind,
# NetworkKind, RepeatMode, theme/font/gesture enums are stored
# via .name and read back via valueOf / entries.firstOrNull).
# Renaming a constant would silently break existing user data,
# so keep our enum constant names and the values()/valueOf()
# members R8 needs to resolve them.
-keepclassmembers enum io.github.asterlywin.navora.** {
    <fields>;
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# SMBJ/mbassy optional desktop-only classes absent on Android (R8 missing-class errors).
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**
