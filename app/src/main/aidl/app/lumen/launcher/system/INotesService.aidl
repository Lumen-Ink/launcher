package app.lumen.launcher.system;

import app.lumen.launcher.system.INotesCallback;

/**
 * Lumen → Dienstprozess. Alles oneway: Nothing OS friert den Dienstprozess beim Wischen kurz ein,
 * und Lumen darf dann nicht auf eine Antwort warten.
 */
oneway interface INotesService {
    void register(INotesCallback callback);
    void cancel(in String[] keys);
}
