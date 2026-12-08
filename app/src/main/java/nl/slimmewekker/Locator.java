package nl.slimmewekker;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.HandlerThread;
import android.os.SystemClock;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Bepaalt de huidige locatie (blokkerend, met een maximale wachttijd). */
final class Locator {
    private Locator() {}

    static boolean hasPermission(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static Location get(Context c, long timeoutMs) {
        if (!hasPermission(c)) return null;
        LocationManager lm = c.getSystemService(LocationManager.class);
        if (lm == null || !lm.isLocationEnabled()) return null;
        Location last = lastKnown(lm);
        if (last != null && ageMs(last) < 2 * 60_000 && last.getAccuracy() <= 100) return last;
        Location fresh = current(lm, timeoutMs);
        if (fresh != null) return fresh;
        if (last != null && ageMs(last) < 30 * 60_000) return last;
        return null;
    }

    private static long ageMs(Location l) {
        return (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 1_000_000L;
    }

    @SuppressLint("MissingPermission")
    private static Location lastKnown(LocationManager lm) {
        Location best = null;
        for (String p : lm.getProviders(true)) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getElapsedRealtimeNanos() > best.getElapsedRealtimeNanos())) best = l;
            } catch (SecurityException ignored) {
            }
        }
        return best;
    }

    private static String pick(LocationManager lm) {
        if (Build.VERSION.SDK_INT >= 31 && lm.hasProvider(LocationManager.FUSED_PROVIDER)
                && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)) return LocationManager.FUSED_PROVIDER;
        if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) return LocationManager.NETWORK_PROVIDER;
        if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) return LocationManager.GPS_PROVIDER;
        return null;
    }

    @SuppressLint("MissingPermission")
    private static Location current(LocationManager lm, long timeoutMs) {
        String provider = pick(lm);
        if (provider == null) return null;
        final Location[] out = new Location[1];
        final CountDownLatch latch = new CountDownLatch(1);
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                CancellationSignal cs = new CancellationSignal();
                ExecutorService ex = Executors.newSingleThreadExecutor();
                lm.getCurrentLocation(provider, cs, ex, l -> {
                    out[0] = l;
                    latch.countDown();
                });
                if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) cs.cancel();
                ex.shutdown();
            } else {
                HandlerThread ht = new HandlerThread("locatie");
                ht.start();
                LocationListener ll = new LocationListener() {
                    @Override public void onLocationChanged(Location l) {
                        out[0] = l;
                        latch.countDown();
                    }
                    @Override public void onStatusChanged(String p, int s, Bundle b) {}
                    @Override public void onProviderEnabled(String p) {}
                    @Override public void onProviderDisabled(String p) {}
                };
                lm.requestLocationUpdates(provider, 0, 0f, ll, ht.getLooper());
                latch.await(timeoutMs, TimeUnit.MILLISECONDS);
                lm.removeUpdates(ll);
                ht.quitSafely();
            }
        } catch (Exception ignored) {
        }
        return out[0];
    }
}
