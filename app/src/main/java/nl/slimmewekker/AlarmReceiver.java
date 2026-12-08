package nl.slimmewekker;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Wordt door Android gewekt op het tijdstip van de wekker. */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        AlarmService.acquireWake(c);
        Intent s = new Intent(c, AlarmService.class).setAction(AlarmService.ACTION_EVALUATE);
        if (i.getExtras() != null) s.putExtras(i.getExtras());
        c.startForegroundService(s);
    }
}
