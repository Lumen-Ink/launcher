package app.lumen.launcher.shizuku;

import app.lumen.launcher.shizuku.IPowerKeyCallback;

interface IPowerKeyService {
    void destroy() = 16777114; // von Shizuku vorgegebene Nummer

    /** Prüft alle Voraussetzungen und erteilt Lumen die zwei Rechte. null = in Ordnung, sonst der Grund. */
    String prepare() = 1;
    boolean arm(IPowerKeyCallback callback) = 2;
    void disarm() = 3;
    oneway void lock(int id) = 4;
    oneway void skip(int id) = 5;
}
