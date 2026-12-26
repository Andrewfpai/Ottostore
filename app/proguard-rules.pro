# Ottostore uses no reflection of its own. WorkManager and Compose ship their own consumer rules.
# Keep the worker class name stable so scheduled work survives app updates.
-keep class app.ottostore.UpdateWorker { <init>(...); }
