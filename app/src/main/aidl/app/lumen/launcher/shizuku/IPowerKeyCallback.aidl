package app.lumen.launcher.shizuku;

/** Helfer → Lumen. Der Helfer wartet nie auf Lumen, notfalls sperrt er selbst. */
oneway interface IPowerKeyCallback {
    void onPress(int id);
    /** Doch kein einfacher Druck, z. B. Doppeldruck für die Kamera. */
    void onCancel(int id);
    /** Der Helfer hat aufgegeben und die normale Taste wiederhergestellt. */
    void onStopped();
}
