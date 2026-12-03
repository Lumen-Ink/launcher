# Compose, AndroidX, Media3, OkHttp und Coil bringen ihre eigenen Consumer-Regeln mit.

# Shizuku startet diese Klasse über ihren Namen in einem eigenen Prozess
-keep class app.lumen.launcher.shizuku.SystemActionsService { *; }
-keep class app.lumen.launcher.shizuku.PowerKeyService { *; }
