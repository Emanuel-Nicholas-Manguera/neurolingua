package app.neurolingua.mobile;

import android.Manifest;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

final class VisitLocation implements LocationListener {
    static final int PERMISSION=732;
    private static final long WINDOW_MS=90_000;
    private final MainActivity activity;
    private final AssessmentStore visits;
    private final LocationManager manager;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService maps=Executors.newSingleThreadExecutor();
    private final ExecutorService names=Executors.newSingleThreadExecutor();
    private final Runnable finishFix=this::resolve;
    private long id, started, generation;
    private boolean collecting, resolving, closed;
    boolean permissionPending;
    private Location best;

    VisitLocation(MainActivity activity,AssessmentStore visits) {
        this.activity=activity;
        this.visits=visits;
        manager=activity.getSystemService(LocationManager.class);
    }
    private boolean granted(String name) {return activity.checkSelfPermission(name)==PackageManager.PERMISSION_GRANTED;}
    private boolean fine() {return granted(Manifest.permission.ACCESS_FINE_LOCATION);}
    private boolean allowed() {return fine() || granted(Manifest.permission.ACCESS_COARSE_LOCATION);}

    void begin(long visitId) {
        if(closed || permissionPending || collecting || resolving) return;
        started=visits.pendingLocation(visitId);
        if(started==0) return;
        id=visitId;
        if(Math.abs(System.currentTimeMillis()-started)>WINDOW_MS) {complete(PhilippineOrientation.Place.UNKNOWN);return;}
        if(!allowed()) {
            if(!permissionPending) {
                permissionPending=true;
                activity.requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION},PERMISSION);
            }
            return;
        }
        permissionPending=false;
        startFix();
    }

    void permissionResult(long visitId) {
        permissionPending=false;
        if(!allowed()) {id=visitId;complete(PhilippineOrientation.Place.UNKNOWN);return;}
        begin(visitId);
    }

    @SuppressWarnings("MissingPermission")
    private void startFix() {
        if(manager==null) {complete(PhilippineOrientation.Place.UNKNOWN);return;}
        collecting=true;
        best=null;
        boolean listening=false;
        String[] providers = android.os.Build.VERSION.SDK_INT >= 31
                ? new String[]{LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER}
                : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER};
        for(String provider:providers) {
            if(provider.equals(LocationManager.GPS_PROVIDER) && !fine()) continue;
            try {
                if(!manager.isProviderEnabled(provider)) continue;
                consider(manager.getLastKnownLocation(provider));
                manager.requestLocationUpdates(provider,0L,0f,this,Looper.getMainLooper());
                listening=true;
            } catch(SecurityException | IllegalArgumentException ignored) { }
        }
        if(!listening || best!=null && (best.getAccuracy()<=25 || !fine())) {resolve();return;}
        main.postDelayed(finishFix,Math.min(45_000,Math.max(0,started+WINDOW_MS-System.currentTimeMillis())));
    }

    private void consider(Location location) {
        if(location==null || !location.hasAccuracy() || !Float.isFinite(location.getAccuracy()) || location.getAccuracy()<=0) return;
        long age=TimeUnit.NANOSECONDS.toMillis(SystemClock.elapsedRealtimeNanos()-location.getElapsedRealtimeNanos());
        if(age<0 || age>45_000 || Math.abs(location.getTime()-started)>WINDOW_MS) return;
        if(best==null || location.getAccuracy()<best.getAccuracy()) best=new Location(location);
    }
    @Override public void onLocationChanged(Location location) {
        if(!collecting) return;
        consider(location);
        if(best!=null && (best.getAccuracy()<=25 || !fine())) resolve();
    }
    @Override public void onProviderEnabled(String provider) {}
    @Override public void onProviderDisabled(String provider) {}
    @Override public void onStatusChanged(String provider,int status,Bundle extras) {}

    private void stopUpdates() {
        main.removeCallbacks(finishFix);
        if(collecting && manager!=null) {
            try {manager.removeUpdates(this);} catch(SecurityException ignored) {}
        }
        collecting=false;
    }

    private void resolve() {
        stopUpdates();
        Location fix=best;
        best=null;
        if(fix==null) {complete(PhilippineOrientation.Place.UNKNOWN);return;}
        boolean precise=fine();
        long ticket=generation;
        resolving=true;
        maps.execute(()->{
            PhilippineOrientation.Place place=PhilippineOrientation.Place.UNKNOWN;
            try {
                place=new OrientationMap(activity.getAssets()).lookup(fix.getLatitude(),fix.getLongitude(),fix.getAccuracy(),precise);
                if(precise && fix.getAccuracy()<=25 && !place.city().isEmpty() && place.venue().isEmpty() && Geocoder.isPresent()) {
                    String city=place.city();
                    Future<String> search=names.submit(()->featureAt(fix,city));
                    try {
                        String venue=search.get(2200,TimeUnit.MILLISECONDS);
                        if(!venue.isEmpty()) place=new PhilippineOrientation.Place(place.country(),place.region(),city,place.district(),venue);
                    } finally {search.cancel(true);}
                }
            } catch(Exception ignored) { /* Keep independently resolved map fields when the geocoder is unavailable. */ }
            PhilippineOrientation.Place result=place;
            main.post(()->{if(!closed && generation==ticket) {resolving=false;complete(result);}});
        });
    }

    @SuppressWarnings("deprecation")
    private String featureAt(Location fix,String city) throws java.io.IOException {
        List<Address> addresses=new Geocoder(activity,Locale.ENGLISH).getFromLocation(fix.getLatitude(),fix.getLongitude(),3);
        if(addresses==null) return "";
        String match="";
        for(Address address:addresses) {
            if(!"PH".equalsIgnoreCase(address.getCountryCode()) || !address.hasLatitude() || !address.hasLongitude()
                    || !PhilippineOrientation.cityName(city).equals(PhilippineOrientation.cityName(address.getLocality()))) continue;
            String name=address.getFeatureName();
            String norm=PhilippineOrientation.plain(name);
            if(!norm.matches(".*\\b(mall|hospital|university|museum|cathedral|library|clinic|school|hotel|airport|supermarket)\\b.*|sm city .+")
                    || norm.matches(".*\\b(road|street|avenue|barangay|highway|boulevard)\\b.*")) continue;
            float[] distance={0};
            Location.distanceBetween(fix.getLatitude(),fix.getLongitude(),address.getLatitude(),address.getLongitude(),distance);
            if(distance[0]+fix.getAccuracy()>32) continue;
            if(!match.isEmpty() && !match.equalsIgnoreCase(name)) return "";
            match=name;
        }
        return match;
    }

    private void complete(PhilippineOrientation.Place place) {visits.settleLocation(id,place);activity.locationReady(id);}
    void suspend() {
        stopUpdates();
        best=null;
        // A fix already captured at the start can finish resolving without another location request.
    }
    void close() {
        closed=true;
        generation++;
        suspend();
        maps.shutdownNow();
        names.shutdownNow();
    }
}
