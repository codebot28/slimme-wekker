package nl.slimmewekker;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

/** Telt hoeveel schermen van de app te zien zijn, zodat een update je nooit onderbreekt. */
final class OpenScreens implements Application.ActivityLifecycleCallbacks {
    static volatile int count = 0;

    @Override public void onActivityStarted(Activity a) { count++; }
    @Override public void onActivityStopped(Activity a) { count--; }
    @Override public void onActivityCreated(Activity a, Bundle b) {}
    @Override public void onActivityResumed(Activity a) {}
    @Override public void onActivityPaused(Activity a) {}
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
    @Override public void onActivityDestroyed(Activity a) {}
}
