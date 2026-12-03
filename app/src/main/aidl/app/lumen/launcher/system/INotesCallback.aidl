package app.lumen.launcher.system;

import android.app.PendingIntent;
import android.os.Bundle;

/** Dienstprozess → Lumen. */
oneway interface INotesCallback {
    void onNotes(in List<Bundle> notes);
    /** connected: Mitteilungen kommen an. urgent: Anruf oder Wecker ist da. launch: dessen Seite, nur beim Eingang. */
    void onState(boolean connected, boolean urgent, in PendingIntent launch);
}
