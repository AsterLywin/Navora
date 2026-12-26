# Navora ProGuard rules (phase 1: defaults are enough).

# SMBJ/mbassy optional desktop-only classes absent on Android (R8 missing-class errors).
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**
