package app.morphe.extension.shared.patches.map;

import static app.morphe.extension.shared.StringRef.str;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.SafeLog;
import app.morphe.extension.shared.patches.toolkit.ReflectionCache;

@SuppressWarnings("unused")
public class PhotosMapHelper {
    private static final String GMS_CORE_PACKAGE_NAME = "app.revanced.android.gms";

    private static volatile Boolean sMapStyleAvailable = null;

    private static volatile Object sAttachedMapObj;
    private static volatile LocationSourceBinder sLocationSource;
    private static volatile android.location.Location sLastLocation;
    private static android.location.LocationListener sContinuousListener;
    private static volatile Object sMapExploreController;
    private static volatile java.lang.ref.WeakReference<Object> sCurrentMixinRef;
    private static final AtomicBoolean sIsLocatingAnimation = new AtomicBoolean(false);
    private static volatile Object sAppCameraIdleListener;
    private static volatile Object sAppMapClickListener;
    private static volatile Object sGoogleMapDelegate;
    private static final Set<Object> sWrappedMapObjects = Collections.newSetFromMap(new WeakHashMap<>());
    private static final AtomicBoolean sInitialSelectionCleared = new AtomicBoolean(false);

    private static volatile Class<?> sCachedCameraUpdateFactoryClass = null;
    private static volatile Method sCachedCameraUpdateZoomMethod = null;
    private static final AtomicBoolean sDumpedGoogleMapImplFields = new AtomicBoolean(false);

    // Patch-time bound symbols (rewritten by GmsCoreMaps via returnEarly)
    private static String getBoundMixinContextField() { return ""; }
    private static String getBoundMixinFabField() { return "m"; }
    private static String getBoundMixinFocusedField() { return "h"; }
    private static String getBoundMixinPendingField() { return "j"; }
    private static String getBoundMixinMapField() { return ""; }
    private static String getBoundMixinTintMethod() { return "b"; }
    private static String getBoundMapSetMyLocationMethod() { return "f"; }
    private static String getBoundMapExploreCameraIdleMethod() { return "ba"; }
    private static String getBoundCameraUpdateFactoryClass() { return ""; }
    private static String getBoundCameraUpdateZoomMethod() { return ""; }

    private static volatile Class<?> sCachedMixinClass;
    private static volatile Field sMixinContextField;
    private static volatile Field sMixinFabField;
    private static volatile Field sMixinFocusedField;
    private static volatile Field sMixinPendingField;
    private static volatile Field sMixinMapField;
    private static volatile Method sMixinTintMethod;

    private static void setAccessibleSafe(java.lang.reflect.AccessibleObject member) {
        if (member != null) {
            try { member.setAccessible(true); } catch (SecurityException ignored) {}
        }
    }

    private static Object readFieldSafe(Field f, Object target) {
        if (f == null) return null;
        try {
            setAccessibleSafe(f);
            return f.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Field getDeclaredFieldIfNamed(Class<?> clazz, String name) {
        return (name != null && !name.isEmpty()) ? ReflectionCache.getDeclaredFieldOrNull(clazz, name) : null;
    }

    private static void ensureMixinReflection(Class<?> clazz) {
        if (sCachedMixinClass == clazz) return;
        Field ctxF = getDeclaredFieldIfNamed(clazz, getBoundMixinContextField());
        if (ctxF == null) {
            for (Field f : ReflectionCache.getDeclaredFields(clazz)) {
                if (Context.class.isAssignableFrom(f.getType())) {
                    setAccessibleSafe(f);
                    ctxF = f;
                    break;
                }
            }
        }
        Field fabF = getDeclaredFieldIfNamed(clazz, getBoundMixinFabField());
        Field focF = getDeclaredFieldIfNamed(clazz, getBoundMixinFocusedField());
        Field pendF = getDeclaredFieldIfNamed(clazz, getBoundMixinPendingField());
        Field mapF = getDeclaredFieldIfNamed(clazz, getBoundMixinMapField());
        String tintName = getBoundMixinTintMethod();
        Method tintM = (tintName != null && !tintName.isEmpty())
                ? ReflectionCache.getDeclaredMethodOrNull(clazz, tintName, boolean.class)
                : null;
        sMixinContextField = ctxF;
        sMixinFabField = fabF;
        sMixinFocusedField = focF;
        sMixinPendingField = pendF;
        sMixinMapField = mapF;
        sMixinTintMethod = tintM;
        sCachedMixinClass = clazz;
    }

    private static Activity unwrapActivity(Context context) {
        Context cur = context;
        while (cur instanceof android.content.ContextWrapper) {
            if (cur instanceof Activity) {
                return (Activity) cur;
            }
            cur = ((android.content.ContextWrapper) cur).getBaseContext();
        }
        return null;
    }

    private static final int[] LOCATION_PUSH_CODES = {1, 2};
    private static final android.os.Handler sMainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final android.os.Handler sCameraIdleHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final Runnable sCameraIdleRunnable = () -> doTriggerGmsCameraIdle();

    private interface LocationApplier {
        void onLocation(android.location.Location loc);
    }

    public static class LocationSourceBinder extends android.os.Binder implements android.os.IInterface {
        private volatile android.os.IBinder listenerBinder;

        public LocationSourceBinder() {
            attachInterface(this, "com.google.android.gms.maps.internal.ILocationSourceDelegate");
        }

        @Override
        public android.os.IBinder asBinder() {
            return this;
        }

        @Override
        protected boolean onTransact(int code, android.os.Parcel data, android.os.Parcel reply, int flags) throws android.os.RemoteException {
            if (code == INTERFACE_TRANSACTION) {
                reply.writeString("com.google.android.gms.maps.internal.ILocationSourceDelegate");
                return true;
            }
            if (code == 1 || code == 0) { // activate(IOnLocationChangeListener listener)
                data.enforceInterface("com.google.android.gms.maps.internal.ILocationSourceDelegate");
                android.os.IBinder b = data.readStrongBinder();
                this.listenerBinder = b;
                SafeLog.d("MorpheLocation", "LocationSourceBinder: activated with listener " + b + " (code " + code + ")");
                android.location.Location loc = sLastLocation;
                if (loc == null) {
                    loc = getSafeLastKnownLocation(Utils.getContext());
                    if (loc != null) sLastLocation = loc;
                }
                if (loc != null) {
                    pushLocation(loc);
                }
                if (reply != null) reply.writeNoException();
                return true;
            } else if (code == 2) { // deactivate()
                data.enforceInterface("com.google.android.gms.maps.internal.ILocationSourceDelegate");
                SafeLog.d("MorpheLocation", "LocationSourceBinder: deactivate() received, cleared listener");
                this.listenerBinder = null;
                if (reply != null) reply.writeNoException();
                return true;
            }
            return super.onTransact(code, data, reply, flags);
        }

        public void pushLocation(android.location.Location loc) {
            android.os.IBinder b = this.listenerBinder;
            if (b == null || loc == null) return;
            if (!b.isBinderAlive() || !b.pingBinder()) {
                this.listenerBinder = null;
                return;
            }
            android.location.Location pushLoc = new android.location.Location(loc);
            if (pushLoc.getProvider() == null || pushLoc.getProvider().isEmpty()) {
                pushLoc.setProvider("fused");
            }
            if (pushLoc.getTime() == 0) {
                pushLoc.setTime(System.currentTimeMillis());
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
                if (pushLoc.getElapsedRealtimeNanos() == 0) {
                    pushLoc.setElapsedRealtimeNanos(android.os.SystemClock.elapsedRealtimeNanos());
                }
            }
            if (!pushLoc.hasAccuracy() || pushLoc.getAccuracy() <= 0.0f) {
                pushLoc.setAccuracy(15.0f);
            }

            for (int code : LOCATION_PUSH_CODES) {
                if (!b.isBinderAlive()) {
                    this.listenerBinder = null;
                    break;
                }
                android.os.Parcel p = android.os.Parcel.obtain();
                android.os.Parcel reply = android.os.Parcel.obtain();
                try {
                    p.writeInterfaceToken("com.google.android.gms.maps.internal.IOnLocationChangeListener");
                    p.writeInt(1); // indicates Parcelable exists
                    pushLoc.writeToParcel(p, 0);
                    boolean sent = b.transact(code, p, reply, 0);
                    if (sent) {
                        reply.readException();
                        SafeLog.d("MorpheLocation", "Native Location pushed via transact " + code + ": "
                                + pushLoc.getLatitude() + ", " + pushLoc.getLongitude()
                                + " (acc=" + pushLoc.getAccuracy() + "m)");
                        break;
                    }
                } catch (Throwable t) {
                    if (t instanceof android.os.DeadObjectException || !b.isBinderAlive()) {
                        this.listenerBinder = null;
                        break;
                    }
                } finally {
                    p.recycle();
                    reply.recycle();
                }
            }
        }
    }

    public static boolean isMapStyleAvailable(Context context) {
        if (sMapStyleAvailable != null) {
            return sMapStyleAvailable;
        }
        if (context == null) context = Utils.getContext();
        if (context == null) return false;
        try {
            Context gmsContext = context.createPackageContext(GMS_CORE_PACKAGE_NAME, Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY);
            if (gmsContext != null) {
                try (java.io.InputStream is = gmsContext.getAssets().open("style-microg-normal-mapbox.json")) {
                    sMapStyleAvailable = true;
                    return true;
                } catch (Throwable ignored) {}

                try (java.io.InputStream is = gmsContext.getAssets().open("style-microg-normal-openfreemap.json")) {
                    sMapStyleAvailable = true;
                    return true;
                } catch (Throwable ignored) {}

                try (java.io.InputStream is = gmsContext.getAssets().open("style-microg-normal-stadia.json")) {
                    sMapStyleAvailable = true;
                    return true;
                } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            Logger.printException(() -> "isMapStyleAvailable check failed", t);
        }
        sMapStyleAvailable = false;
        return false;
    }

    public static boolean isInfoPanelMapKillswitched(boolean originalValue) {
        if (originalValue) {
            return true;
        }
        Context ctx = Utils.getContext();
        if (!isMapStyleAvailable(ctx)) {
            Logger.printInfo(() -> "MicroG GmsCore lacks Mapbox style assets: killswitching Info Panel map to prevent crash (#67)");
            return true;
        }
        return false;
    }

    public static int adjustScrollPosition(int pos) {
        if (pos <= 1) {
            SafeLog.d("MorpheLocation", "adjustScrollPosition: adjusting pos " + pos + " to 0 (top header)");
            return 0;
        }
        return pos;
    }

    public static int adjustScrollOffset(int pos, int offset) {
        if (pos <= 1) {
            SafeLog.d("MorpheLocation", "adjustScrollOffset: resetting offset " + offset + " to 0 for pos " + pos);
            return 0;
        }
        return offset;
    }

    public static int adjustScrollTargetPosition(int pos) {
        return adjustScrollPosition(pos);
    }

    public static void clearMarkerSelection() {
        // No-op: Marker selection is natively managed by Google Photos.
    }

    @SuppressLint("MissingPermission")
    public static android.location.Location getSafeLastKnownLocation(Context context) {
        if (context == null) context = Utils.getContext();
        if (context == null) return sLastLocation;
        try {
            android.location.LocationManager lm = (android.location.LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
            if (lm != null) {
                if (Build.VERSION.SDK_INT >= 31) {
                    try {
                        if (lm.isProviderEnabled(android.location.LocationManager.FUSED_PROVIDER)) {
                            android.location.Location l = lm.getLastKnownLocation(android.location.LocationManager.FUSED_PROVIDER);
                            if (l != null) return l;
                        }
                    } catch (Throwable ignored) {}
                }
                try {
                    if (lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)) {
                        android.location.Location l = lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);
                        if (l != null) return l;
                    }
                } catch (Throwable ignored) {}
                try {
                    if (lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)) {
                        android.location.Location l = lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER);
                        if (l != null) return l;
                    }
                } catch (Throwable ignored) {}
                try {
                    android.location.Location l = lm.getLastKnownLocation(android.location.LocationManager.PASSIVE_PROVIDER);
                    if (l != null) return l;
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return sLastLocation;
    }

    public static void onCurrentLocationMixinTintUpdated(Object mixinObj, boolean active) {
        if (!active) {
            StackTraceElement[] stack = Thread.currentThread().getStackTrace();
            for (StackTraceElement elem : stack) {
                if ("onClick".equals(elem.getMethodName())) {
                    SafeLog.d("MorpheLocation", "CurrentLocationMixin.b(false) invoked from onClick! Redirecting to handleCurrentLocation()");
                    handleCurrentLocation(mixinObj);
                    return;
                }
            }
        }
    }

    public static void initMapLocation(Object mixinObj) {
        if (mixinObj == null) return;
        try {
            SafeLog.d("MorpheLocation", "initMapLocation called for: " + mixinObj.getClass().getName());

            if (sContinuousListener != null) {
                try {
                    Context ctx = Utils.getContext();
                    if (ctx != null) {
                        android.location.LocationManager lm = (android.location.LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
                        if (lm != null) {
                            lm.removeUpdates(sContinuousListener);
                            SafeLog.d("MorpheLocation", "initMapLocation: unregistered previous sContinuousListener");
                        }
                    }
                } catch (Throwable ignored) {}
                sContinuousListener = null;
            }

            sAttachedMapObj = null;
            sLocationSource = null;
            sGoogleMapDelegate = null;
            sMapExploreController = null;
            sCameraIdleHandler.removeCallbacksAndMessages(null);
            sIsLocatingAnimation.set(false);

            sCurrentMixinRef = new java.lang.ref.WeakReference<>(mixinObj);
            sInitialSelectionCleared.set(false);
            if (sMapExploreController == null) {
                sMapExploreController = findMapExploreController(mixinObj);
            }

            android.location.Location initLoc = getSafeLastKnownLocation(Utils.getContext());
            if (initLoc != null) {
                sLastLocation = initLoc;
                SafeLog.d("MorpheLocation", "initMapLocation: seeded sLastLocation=" + initLoc.getLatitude() + "," + initLoc.getLongitude());
            }

            final Object finalMixin = mixinObj;
            Runnable pollRunnable = new Runnable() {
                int attempts = 0;
                @Override
                public void run() {
                    try {
                        Object mapObj = findMapObject(finalMixin);
                        if (mapObj != null) {
                            SafeLog.d("MorpheLocation", "initMapLocation: mapObj found on attempt " + attempts);
                            wrapGoogleMapIfNeeded(mapObj);
                            android.os.IBinder mapBinder = extractMapBinder(mapObj);
                            if (mapBinder != null) {
                                if (sLocationSource == null) {
                                    sLocationSource = new LocationSourceBinder();
                                }
                                if (sAttachedMapObj != mapObj || sLocationSource.listenerBinder == null) {
                                    sAttachedMapObj = mapObj;
                                    setLocationSource(mapBinder, sLocationSource);
                                }
                            }
                        } else if (attempts < 8) {
                            attempts++;
                            sMainHandler.postDelayed(this, 300);
                        }
                    } catch (Throwable t) {
                        SafeLog.e("MorpheLocation", "initMapLocation error in poll", t);
                    }
                }
            };
            pollRunnable.run();
        } catch (Throwable t) {
            SafeLog.e("MorpheLocation", "initMapLocation outer exception", t);
        }
    }

    @SuppressLint({"MissingPermission", "NewApi"})
    public static void handleCurrentLocation(Object currentLocMixinObj) {
        if (currentLocMixinObj == null) return;
        try {
            SafeLog.d("MorpheLocation", "handleCurrentLocation triggered with: " + currentLocMixinObj.getClass().getName());
            Class<?> clazz = currentLocMixinObj.getClass();
            ensureMixinReflection(clazz);
            Context context = null;
            if (sMixinContextField != null) {
                try { context = (Context) sMixinContextField.get(currentLocMixinObj); } catch (Throwable ignored) {}
            }
            if (context == null) {
                SafeLog.e("MorpheLocation", "Context not found on mixin");
                return;
            }

            final Context finalContext = context;
            final Object finalMixin = currentLocMixinObj;

            boolean hasFine = context.checkCallingOrSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
            boolean hasCoarse = context.checkCallingOrSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
            if (!hasFine && !hasCoarse) {
                SafeLog.w("MorpheLocation", "Location permission not granted to Google Photos");
                Activity activity = unwrapActivity(context);
                if (activity != null) {
                    final Activity finalAct = activity;
                    sMainHandler.post(() -> {
                        try {
                            android.widget.Toast.makeText(finalAct, "Location permission required for map", android.widget.Toast.LENGTH_SHORT).show();
                            if (Build.VERSION.SDK_INT >= 23) {
                                finalAct.requestPermissions(new String[]{
                                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                                }, 1001);
                            }
                        } catch (Throwable t) {
                            SafeLog.e("MorpheLocation", "Failed to request location permissions", t);
                        }
                    });
                }
                return;
            }

            android.location.LocationManager lm = (android.location.LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) {
                SafeLog.e("MorpheLocation", "LocationManager is null");
                return;
            }

            boolean isGpsEnabled = false;
            boolean isNetworkEnabled = false;
            boolean isFusedEnabled = false;
            try {
                isGpsEnabled = lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER);
            } catch (Exception ignored) {}
            try {
                isNetworkEnabled = lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER);
            } catch (Exception ignored) {}
            try {
                if (Build.VERSION.SDK_INT >= 31) {
                    isFusedEnabled = lm.isProviderEnabled(android.location.LocationManager.FUSED_PROVIDER);
                }
            } catch (Exception ignored) {}

            if (!isGpsEnabled && !isNetworkEnabled && !isFusedEnabled) {
                SafeLog.w("MorpheLocation", "Location providers are disabled on device");
                sMainHandler.post(() -> {
                    try {
                        android.widget.Toast.makeText(finalContext, "Please enable Location in device settings", android.widget.Toast.LENGTH_SHORT).show();
                    } catch (Throwable ignored) {}
                });
                return;
            }

            if (sContinuousListener != null) {
                try {
                    lm.removeUpdates(sContinuousListener);
                } catch (Throwable ignored) {}
                sContinuousListener = null;
            }

            sCurrentMixinRef = new java.lang.ref.WeakReference<>(currentLocMixinObj);
            sIsLocatingAnimation.set(true);
            if (sMapExploreController == null) {
                sMapExploreController = findMapExploreController(currentLocMixinObj);
            }

            if (sMixinPendingField != null) {
                try { sMixinPendingField.setBoolean(finalMixin, false); } catch (Throwable ignored) {}
            }
            if (sMixinFocusedField != null) {
                try { sMixinFocusedField.setBoolean(finalMixin, false); } catch (Throwable ignored) {}
            }

            final AtomicBoolean cameraAnimated = new AtomicBoolean(false);

            LocationApplier applyLocation = (loc) -> {
                if (loc == null) return;
                sLastLocation = loc;
                SafeLog.d("MorpheLocation", "Applying location: " + loc.getLatitude() + ", " + loc.getLongitude());

                sMainHandler.post(() -> {
                    try {
                        Object mapObj = findMapObject(finalMixin);
                        if (mapObj == null) {
                            SafeLog.e("MorpheLocation", "Map object not found on mixin");
                            return;
                        }
                        wrapGoogleMapIfNeeded(mapObj);

                        android.os.IBinder mapBinder = extractMapBinder(mapObj);
                        if (mapBinder != null) {
                            if (sLocationSource == null) {
                                sLocationSource = new LocationSourceBinder();
                            }
                            if (sAttachedMapObj != mapObj || sLocationSource.listenerBinder == null) {
                                sAttachedMapObj = mapObj;
                                setLocationSource(mapBinder, sLocationSource);
                            }
                            setMyLocationEnabled(mapBinder, true);
                        }
                        try {
                            String setMyLocName = getBoundMapSetMyLocationMethod();
                            if (setMyLocName != null && !setMyLocName.isEmpty()) {
                                Method m = ReflectionCache.getMethodOrNull(mapObj.getClass(), setMyLocName, boolean.class);
                                if (m != null) {
                                    m.invoke(mapObj, true);
                                    SafeLog.d("MorpheLocation", "Invoked map." + setMyLocName + "(true)");
                                }
                            }
                        } catch (Throwable ignored) {}

                        if (sLocationSource != null) {
                            sLocationSource.pushLocation(loc);
                        }

                        if (cameraAnimated.compareAndSet(false, true)) {
                            if (sContinuousListener != null) {
                                try {
                                    lm.removeUpdates(sContinuousListener);
                                    SafeLog.d("MorpheLocation", "handleCurrentLocation: unregistered sContinuousListener after camera animation");
                                } catch (Throwable ignored) {}
                                sContinuousListener = null;
                            }
                            try {
                                Class<?> latLngClass = ReflectionCache.findClassOrNull(
                                        clazz.getClassLoader(), "com.google.android.gms.maps.model.LatLng");
                                Constructor<?> latLngCtor = latLngClass != null
                                        ? ReflectionCache.getConstructorOrNull(latLngClass, double.class, double.class)
                                        : null;
                                Object latLng = latLngCtor != null
                                        ? latLngCtor.newInstance(loc.getLatitude(), loc.getLongitude())
                                        : null;

                                Object camUpdate = createCameraUpdate(clazz.getClassLoader(), latLng, 15.0f);
                                if (camUpdate != null) {
                                    animateCameraWithUpdate(mapObj, camUpdate);
                                }
                            } catch (Throwable t) {
                                SafeLog.w("MorpheLocation", "Camera animation failed", t);
                            }

                            sCameraIdleHandler.removeCallbacks(sCameraIdleRunnable);
                            sCameraIdleHandler.postDelayed(sCameraIdleRunnable, 600);

                            if (sMixinFocusedField != null) {
                                try { sMixinFocusedField.setBoolean(finalMixin, true); } catch (Throwable ignored) {}
                            }

                            if (sMixinTintMethod != null) {
                                try {
                                    sMixinTintMethod.invoke(finalMixin, true);
                                    SafeLog.d("MorpheLocation", "Invoked mixin." + sMixinTintMethod.getName() + "(true)");
                                } catch (Throwable ignored) {}
                            }

                            if (sMixinFabField != null) {
                                try {
                                    Object fab = sMixinFabField.get(finalMixin);
                                    if (fab instanceof android.widget.ImageView) {
                                        android.widget.ImageView fabView = (android.widget.ImageView) fab;
                                        if (fabView.getDrawable() != null) {
                                            fabView.getDrawable().mutate().setTint(0xFF1A73E8);
                                            SafeLog.d("MorpheLocation", "Directly tinted FAB drawable to active blue");
                                        }
                                    }
                                } catch (Throwable ignored) {}
                            }

                            sMainHandler.postDelayed(() -> {
                                sIsLocatingAnimation.set(false);
                            }, 600);
                        }
                    } catch (Throwable t) {
                        SafeLog.e("MorpheLocation", "Error applying location to map", t);
                    }
                });
            };

            android.location.Location lastLoc = null;
            if (Build.VERSION.SDK_INT >= 31 && isFusedEnabled) {
                try {
                    lastLoc = lm.getLastKnownLocation(android.location.LocationManager.FUSED_PROVIDER);
                } catch (Exception ignored) {}
            }
            if (lastLoc == null && isGpsEnabled) {
                try {
                    lastLoc = lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);
                } catch (Exception ignored) {}
            }
            if (lastLoc == null && isNetworkEnabled) {
                try {
                    lastLoc = lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER);
                } catch (Exception ignored) {}
            }
            if (lastLoc == null) {
                try {
                    lastLoc = lm.getLastKnownLocation(android.location.LocationManager.PASSIVE_PROVIDER);
                } catch (Exception ignored) {}
            }
            if (lastLoc == null) {
                lastLoc = sLastLocation;
            }

            if (lastLoc != null) {
                SafeLog.d("MorpheLocation", "Found lastKnownLocation: " + lastLoc);
                applyLocation.onLocation(lastLoc);
            }

            final boolean finalGps = isGpsEnabled;
            final boolean finalNetwork = isNetworkEnabled;
            final boolean finalFused = isFusedEnabled;
            sMainHandler.post(() -> {
                try {
                    if (sContinuousListener == null && !cameraAnimated.get()) {
                        sContinuousListener = new android.location.LocationListener() {
                            @Override
                            public void onLocationChanged(android.location.Location location) {
                                if (location == null) return;
                                sLastLocation = location;
                                LocationSourceBinder src = sLocationSource;
                                if (src != null) {
                                    src.pushLocation(location);
                                }
                                applyLocation.onLocation(location);
                                try {
                                    lm.removeUpdates(this);
                                    SafeLog.d("MorpheLocation", "sContinuousListener: received fix, removed updates");
                                } catch (Throwable ignored) {}
                                if (sContinuousListener == this) {
                                    sContinuousListener = null;
                                }
                            }
                            @Override public void onStatusChanged(String provider, int status, android.os.Bundle extras) {}
                            @Override public void onProviderEnabled(String provider) {}
                            @Override public void onProviderDisabled(String provider) {}
                        };
                        if (Build.VERSION.SDK_INT >= 31 && finalFused) {
                            try {
                                lm.requestLocationUpdates(android.location.LocationManager.FUSED_PROVIDER, 1000L, 1.0f, sContinuousListener, android.os.Looper.getMainLooper());
                            } catch (Throwable ignored) {}
                        }
                        if (finalGps) {
                            try {
                                lm.requestLocationUpdates(android.location.LocationManager.GPS_PROVIDER, 1000L, 1.0f, sContinuousListener, android.os.Looper.getMainLooper());
                            } catch (Throwable ignored) {}
                        }
                        if (finalNetwork) {
                            try {
                                lm.requestLocationUpdates(android.location.LocationManager.NETWORK_PROVIDER, 1000L, 1.0f, sContinuousListener, android.os.Looper.getMainLooper());
                            } catch (Throwable ignored) {}
                        }
                        SafeLog.d("MorpheLocation", "Registered single-burst LocationListener for map centering");

                        sMainHandler.postDelayed(() -> {
                            if (sContinuousListener != null) {
                                try {
                                    lm.removeUpdates(sContinuousListener);
                                    SafeLog.d("MorpheLocation", "LocationListener timed out after 10s, removed updates");
                                } catch (Throwable ignored) {}
                                sContinuousListener = null;
                            }
                            sIsLocatingAnimation.set(false);
                        }, 10000);
                    }
                } catch (Throwable t) {
                    SafeLog.w("MorpheLocation", "Failed to register location updates", t);
                }
            });

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (Build.VERSION.SDK_INT >= 31 && finalFused) {
                    try {
                        lm.getCurrentLocation(android.location.LocationManager.FUSED_PROVIDER, null, context.getMainExecutor(), loc -> applyLocation.onLocation(loc));
                    } catch (Exception ignored) {}
                }
                if (isGpsEnabled) {
                    try {
                        lm.getCurrentLocation(android.location.LocationManager.GPS_PROVIDER, null, context.getMainExecutor(), loc -> applyLocation.onLocation(loc));
                    } catch (Exception ignored) {}
                }
                if (isNetworkEnabled) {
                    try {
                        lm.getCurrentLocation(android.location.LocationManager.NETWORK_PROVIDER, null, context.getMainExecutor(), loc -> applyLocation.onLocation(loc));
                    } catch (Exception ignored) {}
                }
            }
        } catch (Throwable t) {
            SafeLog.e("MorpheLocation", "handleCurrentLocation exception", t);
        }
    }

    private static void animateCameraWithUpdate(Object mapObj, Object camUpdate) {
        Class<?> cuClass = camUpdate.getClass();
        Method[] mapMethods = ReflectionCache.getMethods(mapObj.getClass());
        for (Method m : mapMethods) {
            Class<?>[] pts = m.getParameterTypes();
            if (pts.length == 2 && (pts[0].isAssignableFrom(cuClass) || cuClass.isAssignableFrom(pts[0]))
                    && (pts[1] == int.class || pts[1] == Integer.class)) {
                try {
                    setAccessibleSafe(m);
                    m.invoke(mapObj, camUpdate, 500);
                    SafeLog.d("MorpheLocation", "Invoked map." + m.getName() + "(camUpdate, 500)");
                    return;
                } catch (Throwable t) {
                    SafeLog.w("MorpheLocation", "Failed invoking " + m.getName() + "(camUpdate, 500)", t);
                }
            }
        }
        for (Method m : mapMethods) {
            Class<?>[] pts = m.getParameterTypes();
            if (pts.length == 1 && (pts[0].isAssignableFrom(cuClass) || cuClass.isAssignableFrom(pts[0]))) {
                try {
                    setAccessibleSafe(m);
                    m.invoke(mapObj, camUpdate);
                    SafeLog.d("MorpheLocation", "Invoked map." + m.getName() + "(camUpdate)");
                    return;
                } catch (Throwable t) {
                    SafeLog.w("MorpheLocation", "Failed invoking " + m.getName() + "(camUpdate)", t);
                }
            }
        }
    }

    private static boolean isGoogleMapDelegateBinder(android.os.IBinder b) {
        if (b == null) return false;
        try {
            String desc = b.getInterfaceDescriptor();
            if (desc != null && (desc.equals("com.google.android.gms.maps.internal.IGoogleMapDelegate")
                    || desc.endsWith("IGoogleMapDelegate"))) {
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean isValidBinderCandidate(android.os.IBinder b) {
        if (b == null) return false;
        try {
            String desc = b.getInterfaceDescriptor();
            if (desc != null && (desc.contains("UiSettings") || desc.contains("Projection")
                    || desc.contains("Panorama") || desc.contains("LocationSource"))) {
                return false;
            }
        } catch (Throwable ignored) {}
        return true;
    }

    private static android.os.IBinder asBinderFromValue(Object val) {
        if (val instanceof android.os.IInterface) {
            return ((android.os.IInterface) val).asBinder();
        }
        if (val instanceof android.os.IBinder) {
            return (android.os.IBinder) val;
        }
        return null;
    }

    private static android.os.IBinder extractMapBinder(Object mapObj) {
        if (mapObj == null) return null;
        try {
            android.os.IBinder fallback = null;
            for (Class<?> clazz = mapObj.getClass(); clazz != null && clazz != Object.class; clazz = clazz.getSuperclass()) {
                for (Field f : ReflectionCache.getDeclaredFields(clazz)) {
                    Object val = readFieldSafe(f, mapObj);
                    if (val == null) continue;

                    android.os.IBinder direct = asBinderFromValue(val);
                    if (direct != null) {
                        if (isGoogleMapDelegateBinder(direct)) {
                            SafeLog.d("MorpheLocation", "Found IGoogleMapDelegate: " + direct);
                            return direct;
                        }
                        if (fallback == null && isValidBinderCandidate(direct)) fallback = direct;
                        continue;
                    }

                    Field mRemote = ReflectionCache.getDeclaredFieldOrNull(val.getClass(), "mRemote");
                    Object remoteObj = readFieldSafe(mRemote, val);
                    if (remoteObj instanceof android.os.IBinder) {
                        android.os.IBinder b = (android.os.IBinder) remoteObj;
                        if (isGoogleMapDelegateBinder(b)) {
                            SafeLog.d("MorpheLocation", "Found IGoogleMapDelegate in mRemote: " + b);
                            return b;
                        }
                        if (fallback == null && isValidBinderCandidate(b)) fallback = b;
                    }

                    for (Field sf : ReflectionCache.getDeclaredFields(val.getClass())) {
                        Object sval = readFieldSafe(sf, val);
                        android.os.IBinder sb = asBinderFromValue(sval);
                        if (sb != null) {
                            if (isGoogleMapDelegateBinder(sb)) {
                                SafeLog.d("MorpheLocation", "Found IGoogleMapDelegate in subfield: " + sb);
                                return sb;
                            }
                            if (fallback == null && isValidBinderCandidate(sb)) fallback = sb;
                        }
                    }
                }
            }
            if (fallback != null) {
                SafeLog.w("MorpheLocation", "Using fallback binder: " + fallback);
                return fallback;
            }
        } catch (Throwable t) {
            SafeLog.e("MorpheLocation", "Error extracting map binder", t);
        }
        return null;
    }

    private static Object extractGoogleMapDelegate(Object mapObj) {
        if (mapObj == null) return null;
        try {
            for (Class<?> clazz = mapObj.getClass(); clazz != null && clazz != Object.class; clazz = clazz.getSuperclass()) {
                for (Field f : ReflectionCache.getDeclaredFields(clazz)) {
                    Object val = readFieldSafe(f, mapObj);
                    if (val instanceof android.os.IInterface) {
                        android.os.IBinder b = ((android.os.IInterface) val).asBinder();
                        if (isGoogleMapDelegateBinder(b)) {
                            return val;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void wrapGoogleMapIfNeeded(Object mapObj) {
        if (mapObj == null || sWrappedMapObjects.contains(mapObj)) return;
        sWrappedMapObjects.add(mapObj);
        try {
            Object delegate = extractGoogleMapDelegate(mapObj);
            if (delegate != null) {
                sGoogleMapDelegate = delegate;
                SafeLog.d("MorpheLocation", "Captured sGoogleMapDelegate: " + delegate.getClass().getName());
            }
        } catch (Throwable t) {
            SafeLog.e("MorpheLocation", "Failed to wrap GoogleMap delegate", t);
        }
    }

    private static void setLocationSource(android.os.IBinder mapBinder, android.os.IBinder locationSource) {
        if (mapBinder == null || locationSource == null) return;
        android.os.Parcel data = android.os.Parcel.obtain();
        android.os.Parcel reply = android.os.Parcel.obtain();
        try {
            data.writeInterfaceToken("com.google.android.gms.maps.internal.IGoogleMapDelegate");
            data.writeStrongBinder(locationSource);
            boolean success = mapBinder.transact(24, data, reply, 0);
            if (success) {
                reply.readException();
                SafeLog.d("MorpheLocation", "Successfully called setLocationSource (transact 24)");
            } else {
                SafeLog.w("MorpheLocation", "transact 24 for setLocationSource returned false");
            }
        } catch (Throwable t) {
            SafeLog.w("MorpheLocation", "transact 24 for setLocationSource failed", t);
        } finally {
            data.recycle();
            reply.recycle();
        }

        try {
            Object target = mapBinder;
            if (target instanceof android.os.IInterface) {
                target = ((android.os.IInterface) target).asBinder();
            }
            Class<?> clazz = target.getClass();
            for (Method m : ReflectionCache.getMethods(clazz)) {
                if ("setLocationSource".equals(m.getName()) && m.getParameterTypes().length == 1) {
                    setAccessibleSafe(m);
                    m.invoke(target, locationSource);
                    SafeLog.d("MorpheLocation", "Invoked setLocationSource directly on " + clazz.getSimpleName());
                    break;
                }
            }
            Field fDefault = ReflectionCache.findFieldInHierarchy(clazz, "defaultLocationEngine");
            Field fCurrent = ReflectionCache.findFieldInHierarchy(clazz, "locationEngine");
            if (fDefault != null && fCurrent != null) {
                Object currentEngine = readFieldSafe(fCurrent, target);
                if (currentEngine != null) {
                    setAccessibleSafe(fDefault);
                    fDefault.set(target, currentEngine);
                    SafeLog.d("MorpheLocation", "Successfully replaced defaultLocationEngine with SourceLocationEngine on " + clazz.getSimpleName());
                }
            }
        } catch (Throwable t) {
            SafeLog.w("MorpheLocation", "Direct setLocationSource reflection failed", t);
        }
    }

    private static void setMyLocationEnabled(android.os.IBinder mapBinder, boolean enabled) {
        if (mapBinder == null) return;
        android.os.Parcel data = android.os.Parcel.obtain();
        android.os.Parcel reply = android.os.Parcel.obtain();
        try {
            data.writeInterfaceToken("com.google.android.gms.maps.internal.IGoogleMapDelegate");
            data.writeInt(enabled ? 1 : 0);
            boolean success = mapBinder.transact(22, data, reply, 0);
            if (success) {
                reply.readException();
                SafeLog.d("MorpheLocation", "Successfully called setMyLocationEnabled (transact 22)");
            }
        } catch (Throwable t) {
            SafeLog.w("MorpheLocation", "transact 22 for setMyLocationEnabled failed", t);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static boolean isMapObject(Object obj) {
        if (obj == null) return false;
        Method[] methods = ReflectionCache.getMethods(obj.getClass());
        boolean hasLocation = false;
        for (Method m : methods) {
            if (m.getReturnType() != null && m.getReturnType().getName().contains("CameraPosition")) {
                return true;
            }
            if (m.getName().equals("f") && m.getParameterTypes().length == 1 && m.getParameterTypes()[0] == boolean.class) {
                hasLocation = true;
            }
        }
        return hasLocation;
    }

    private static Object findMapObject(Object mixin) {
        if (mixin == null) return null;
        Class<?> clazz = mixin.getClass();
        ensureMixinReflection(clazz);
        if (sMixinMapField != null) {
            Object boundMap = readFieldSafe(sMixinMapField, mixin);
            if (boundMap != null) return boundMap;
        }
        for (Field f : ReflectionCache.getDeclaredFields(clazz)) {
            Object val = readFieldSafe(f, mixin);
            if (val == null) continue;

            if (isMapObject(val)) {
                return val;
            }

            for (Method m : ReflectionCache.getDeclaredMethods(val.getClass())) {
                if ((m.getName().equals("a") || m.getName().equals("get")) && m.getParameterTypes().length == 0) {
                    try {
                        setAccessibleSafe(m);
                        Object inner = m.invoke(val);
                        if (inner != null && isMapObject(inner)) {
                            return inner;
                        }
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    private static Object createCameraUpdate(ClassLoader cl, Object latLng, float zoom) {
        if (latLng == null) return null;
        Class<?> latLngClass = latLng.getClass();

        if (sCachedCameraUpdateZoomMethod != null) {
            try {
                Object cu = sCachedCameraUpdateZoomMethod.invoke(null, latLng, zoom);
                if (cu != null) return cu;
            } catch (Throwable ignored) {}
        }

        // Fast path: patch-time bound CameraUpdateFactory class + zoom method (avoids full DEX scan)
        String boundClass = getBoundCameraUpdateFactoryClass();
        String boundMethod = getBoundCameraUpdateZoomMethod();
        if (boundClass != null && !boundClass.isEmpty() && boundMethod != null && !boundMethod.isEmpty()) {
            try {
                Class<?> c = cl != null
                        ? ReflectionCache.loadClassOrNull(cl, boundClass)
                        : ReflectionCache.findClassOrNull(boundClass);
                Method m = c != null ? ReflectionCache.getMethodOrNull(c, boundMethod, latLngClass, float.class) : null;
                if (m != null) {
                    Object cu = m.invoke(null, latLng, zoom);
                    if (cu != null) {
                        sCachedCameraUpdateFactoryClass = c;
                        sCachedCameraUpdateZoomMethod = m;
                        return cu;
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (sCachedCameraUpdateFactoryClass != null) {
            Object cu = invokeCameraUpdateFactory(sCachedCameraUpdateFactoryClass, latLng, zoom, latLngClass);
            if (cu != null) return cu;
        }

        String[] knownClasses = new String[]{
            "bqyk", "defpackage.bqyk",
            "bqll", "defpackage.bqll",
            "bqbb", "defpackage.bqbb",
            "bprq", "defpackage.bprq",
            "brwd", "defpackage.brwd",
            "com.google.android.gms.maps.CameraUpdateFactory"
        };
        for (String clsName : knownClasses) {
            try {
                Class<?> c = ReflectionCache.findClassOrNull(clsName);
                if (c == null && cl != null) {
                    c = ReflectionCache.loadClassOrNull(cl, clsName);
                }
                if (c != null) {
                    Object cu = invokeCameraUpdateFactory(c, latLng, zoom, latLngClass);
                    if (cu != null) {
                        sCachedCameraUpdateFactoryClass = c;
                        return cu;
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (cl != null) {
            try {
                Field pathListField = ReflectionCache.findFieldInHierarchy(cl.getClass(), "pathList");
                if (pathListField != null) {
                    Object pathList = readFieldSafe(pathListField, cl);
                    Field dexElementsField = pathList != null
                            ? ReflectionCache.getDeclaredFieldOrNull(pathList.getClass(), "dexElements")
                            : null;
                    Object[] dexElements = (Object[]) readFieldSafe(dexElementsField, pathList);
                    if (dexElements != null) {
                        for (Object element : dexElements) {
                            if (element == null) continue;
                            Field dexFileField = ReflectionCache.getDeclaredFieldOrNull(element.getClass(), "dexFile");
                            dalvik.system.DexFile dexFile = (dalvik.system.DexFile) readFieldSafe(dexFileField, element);
                            if (dexFile != null) {
                                java.util.Enumeration<String> entries = dexFile.entries();
                                while (entries.hasMoreElements()) {
                                    String className = entries.nextElement();
                                    int dotIdx = className.lastIndexOf('.');
                                    String simpleName = dotIdx >= 0 ? className.substring(dotIdx + 1) : className;
                                    if (simpleName.length() <= 4 || simpleName.endsWith("CameraUpdateFactory")) {
                                        try {
                                            Class<?> candidate = cl.loadClass(className);
                                            Object cu = invokeCameraUpdateFactory(candidate, latLng, zoom, latLngClass);
                                            if (cu != null) {
                                                sCachedCameraUpdateFactoryClass = candidate;
                                                SafeLog.d("MorpheLocation", "Discovered CameraUpdateFactory dynamically: " + className);
                                                return cu;
                                            }
                                        } catch (Throwable ignored) {}
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                SafeLog.w("MorpheLocation", "Dynamic CameraUpdateFactory scan failed", t);
            }
        }

        return null;
    }

    private static Object invokeCameraUpdateFactory(Class<?> c, Object latLng, float zoom, Class<?> latLngClass) {
        try {
            Method[] methods = ReflectionCache.getMethods(c);
            for (Method m : methods) {
                if (Modifier.isStatic(m.getModifiers())) {
                    Class<?>[] pts = m.getParameterTypes();
                    if (pts.length == 2 && pts[0] == latLngClass && (pts[1] == float.class || pts[1] == Float.class)) {
                        setAccessibleSafe(m);
                        Object cu = m.invoke(null, latLng, zoom);
                        if (cu != null) return cu;
                    }
                }
            }
            for (Method m : methods) {
                if (Modifier.isStatic(m.getModifiers())) {
                    Class<?>[] pts = m.getParameterTypes();
                    if (pts.length == 1 && pts[0] == latLngClass) {
                        setAccessibleSafe(m);
                        Object cu = m.invoke(null, latLng);
                        if (cu != null) return cu;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static Object findMapExploreController(Object mixinObj) {
        if (mixinObj == null) return null;
        try {
            Class<?> mixinClass = mixinObj.getClass();
            ensureMixinReflection(mixinClass);
            Context context = (Context) readFieldSafe(sMixinContextField, mixinObj);
            if (context == null) {
                for (Field f : ReflectionCache.getDeclaredFields(mixinClass)) {
                    if (Context.class.isAssignableFrom(f.getType())) {
                        context = (Context) readFieldSafe(f, mixinObj);
                        break;
                    }
                }
            }
            Activity activity = unwrapActivity(context);
            if (activity == null) return null;

            String idleMethod = getBoundMapExploreCameraIdleMethod();
            boolean hasIdleMethod = idleMethod != null && !idleMethod.isEmpty();
            for (Class<?> c = activity.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : ReflectionCache.getDeclaredFields(c)) {
                    Object val = readFieldSafe(f, activity);
                    if (val != null) {
                        String valCls = val.getClass().getName().toLowerCase(Locale.ROOT);
                        if (valCls.contains("mapexplore")) {
                            SafeLog.d("MorpheLocation", "Found MapExploreController by name: " + f.getName() + " (" + val.getClass().getName() + ")");
                            return val;
                        }
                        if (hasIdleMethod && ReflectionCache.getDeclaredMethodOrNull(val.getClass(), idleMethod) != null) {
                            SafeLog.d("MorpheLocation", "Found MapExploreController in field: " + f.getName() + " (" + val.getClass().getName() + ")");
                            return val;
                        }
                    }
                }
            }

            try {
                Class<?> faClass = ReflectionCache.findClassOrNull("androidx.fragment.app.FragmentActivity");
                if (faClass != null && faClass.isInstance(activity)) {
                    Method mGetFM = ReflectionCache.getMethodOrNull(faClass, "getSupportFragmentManager");
                    Object fm = mGetFM != null ? mGetFM.invoke(activity) : null;
                    if (fm != null) {
                        Method mGetFrags = ReflectionCache.getMethodOrNull(fm.getClass(), "getFragments");
                        java.util.List<?> frags = mGetFrags != null ? (java.util.List<?>) mGetFrags.invoke(fm) : null;
                        if (frags != null) {
                            for (Object frag : frags) {
                                if (frag != null && frag.getClass().getName().toLowerCase(Locale.ROOT).contains("mapexplore")) {
                                    SafeLog.d("MorpheLocation", "Found MapExplore fragment: " + frag.getClass().getName());
                                    return frag;
                                }
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        } catch (Throwable t) {
            SafeLog.e("MorpheLocation", "Error finding MapExploreController", t);
        }
        return null;
    }

    private static void triggerGmsCameraIdle() {
        sCameraIdleHandler.removeCallbacks(sCameraIdleRunnable);
        sCameraIdleHandler.postDelayed(sCameraIdleRunnable, 100);
    }

    private static void doTriggerGmsCameraIdle() {
        Object delegate = sGoogleMapDelegate;
        if (delegate == null) return;
        try {
            android.os.IBinder serverBinder = asBinderFromValue(delegate);

            SafeLog.d("MorpheLocation",
                    "triggerGmsCameraIdle: serverBinder=" +
                    (serverBinder != null ? serverBinder.getClass().getName() : "null") +
                    " isLocalBinder=" + (serverBinder instanceof android.os.Binder));

            if (serverBinder != null && sDumpedGoogleMapImplFields.compareAndSet(false, true)) {
                StringBuilder sb = new StringBuilder("GoogleMapImpl fields: ");
                for (Class<?> c = serverBinder.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field f : ReflectionCache.getDeclaredFields(c)) {
                        setAccessibleSafe(f);
                        Object val;
                        try { val = f.get(serverBinder); } catch (Throwable e) { val = "<err>"; }
                        sb.append(f.getName()).append("=").append(val == null ? "null" : val.getClass().getSimpleName()).append(", ");
                    }
                }
                SafeLog.d("MorpheLocation", sb.toString());
            }

            if (serverBinder != null && searchAndFireCameraIdleListener(serverBinder)) return;
            if (delegate != serverBinder && searchAndFireCameraIdleListener(delegate)) return;

            if (serverBinder != null) {
                for (Class<?> c = serverBinder.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    Method m = ReflectionCache.getDeclaredMethodOrNull(c, "onCameraIdle");
                    if (m != null) {
                        m.invoke(serverBinder);
                        SafeLog.d("MorpheLocation",
                                "triggerGmsCameraIdle: called onCameraIdle() on " + c.getSimpleName());
                        return;
                    }
                }
            }

            SafeLog.w("MorpheLocation",
                    "triggerGmsCameraIdle: could not fire camera-idle event");
        } catch (Throwable t) {
            SafeLog.e("MorpheLocation", "triggerGmsCameraIdle failed", t);
        }
    }

    private static boolean searchAndFireCameraIdleListener(Object obj) {
        for (Class<?> c = obj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : ReflectionCache.getDeclaredFields(c)) {
                Object val = readFieldSafe(f, obj);
                if (val == null) continue;

                android.os.IBinder binder = asBinderFromValue(val);
                if (binder != null) {
                    String descriptor = null;
                    try { descriptor = binder.getInterfaceDescriptor(); } catch (Throwable ignored) {}
                    if (descriptor != null && descriptor.toLowerCase(Locale.ROOT).contains("cameraidle")) {
                        SafeLog.d("MorpheLocation",
                                "searchAndFire: found CameraIdle listener in field " + f.getName() +
                                " descriptor=" + descriptor + " on " + c.getSimpleName());
                        Method m = ReflectionCache.getMethodOrNull(val.getClass(), "onCameraIdle");
                        if (m != null) {
                            try {
                                m.invoke(val);
                                SafeLog.d("MorpheLocation", "searchAndFire: invoked via reflection");
                                return true;
                            } catch (IllegalAccessException | java.lang.reflect.InvocationTargetException ignored) {}
                        }
                        try {
                            android.os.Parcel data = android.os.Parcel.obtain();
                            android.os.Parcel reply = android.os.Parcel.obtain();
                            try {
                                data.writeInterfaceToken(descriptor);
                                binder.transact(1, data, reply, 0);
                                reply.readException();
                                SafeLog.d("MorpheLocation", "searchAndFire: invoked via transact(1)");
                            } finally {
                                data.recycle();
                                reply.recycle();
                            }
                            return true;
                        } catch (Throwable t) {
                            SafeLog.w("MorpheLocation", "searchAndFire: transact failed", t);
                        }
                    }
                }
            }
        }
        return false;
    }
}
