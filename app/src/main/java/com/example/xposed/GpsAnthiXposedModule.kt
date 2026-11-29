package com.example.xposed

import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import com.example.BuildConfig
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer
import kotlin.math.cos
import kotlin.random.Random

/**
 * Motor de intercepción Xposed / LSPosed para GPS ANTHI.
 * - Evita el uso de Mock Locations del sistema interceptando directamente LocationManager,
 *   System Server (android) y Google Play Services (FusedLocation / LocationResult).
 * - Enmascara isFromMockProvider(), isMock() y extras sospechosos (Modo Fantasma).
 */
class GpsAnthiXposedModule : IXposedHookLoadPackage {

    companion object {
        private const val TAG = "GPS-ANTHI-Xposed"
        private const val MODULE_PACKAGE = BuildConfig.APPLICATION_ID
        private val SUSPICIOUS_EXTRA_KEYS = listOf(
            "mockLocation",
            "isMock",
            "fakeGps",
            "noGPSLocation",
            "coarseLocation"
        )
    }

    private val hookedListenerClasses = ConcurrentHashMap.newKeySet<String>()
    private val hookedCallbackClasses = ConcurrentHashMap.newKeySet<String>()
    private val hookedConsumerClasses = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var cachedPrefs: XSharedPreferences? = null

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        // 1. Autoverificación del módulo dentro del proceso de GPS ANTHI
        if (lpparam.packageName == MODULE_PACKAGE) {
            hookSelfCheck(lpparam.classLoader)
            return
        }

        // 2. Modo Fantasma / Anti-detección en android.location.Location
        hookLocationAntiDetection(lpparam.classLoader)

        // 3. Intercepción estándar de LocationManager
        hookLocationManager(lpparam.classLoader)

        // 4. Intercepción en System Server (framework "android")
        if (lpparam.packageName == "android") {
            hookSystemLocationService(lpparam.classLoader)
        }

        // 5. Intercepción de Google Play Services / FusedLocationProviderClient / LocationResult
        hookGmsLocationApis(lpparam.classLoader)
    }

    private fun hookSelfCheck(classLoader: ClassLoader) {
        runCatching {
            XposedHelpers.findAndHookMethod(
                "com.example.xposed.XposedHookStatus",
                classLoader,
                "isModuleActive",
                XC_MethodReplacement.returnConstant(true)
            )
            XposedHelpers.findAndHookMethod(
                "com.example.xposed.XposedHookStatus",
                classLoader,
                "getHookFrameworkName",
                XC_MethodReplacement.returnConstant("LSPosed / Fantasma Activo")
            )
        }.onFailure {
            XposedBridge.log("$TAG: Error en self-check hook: ${it.message}")
        }
    }

    private fun hookLocationAntiDetection(classLoader: ClassLoader) {
        val locationClass = XposedHelpers.findClassIfExists("android.location.Location", classLoader) ?: return

        runCatching {
            XposedHelpers.findAndHookMethod(
                locationClass,
                "isFromMockProvider",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (readActiveSnapshot() != null) {
                            param.result = false
                        }
                    }
                }
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                XposedHelpers.findAndHookMethod(
                    locationClass,
                    "isMock",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (readActiveSnapshot() != null) {
                                param.result = false
                            }
                        }
                    }
                )
            }
        }

        runCatching {
            XposedBridge.hookAllMethods(
                locationClass,
                "setIsFromMockProvider",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (readActiveSnapshot() != null && param.args.isNotEmpty()) {
                            param.args[0] = false
                        }
                    }
                }
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                XposedBridge.hookAllMethods(
                    locationClass,
                    "setMock",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (readActiveSnapshot() != null && param.args.isNotEmpty()) {
                                param.args[0] = false
                            }
                        }
                    }
                )
            }
        }

        runCatching {
            XposedHelpers.findAndHookMethod(
                locationClass,
                "getExtras",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (readActiveSnapshot() == null) return
                        val bundle = param.result as? Bundle ?: return
                        val clean = Bundle(bundle)
                        SUSPICIOUS_EXTRA_KEYS.forEach { key -> clean.remove(key) }
                        param.result = clean
                    }
                }
            )
        }
    }

    private fun hookLocationManager(classLoader: ClassLoader) {
        val lmClass = XposedHelpers.findClassIfExists("android.location.LocationManager", classLoader) ?: return

        runCatching {
            XposedBridge.hookAllMethods(
                lmClass,
                "getLastKnownLocation",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val snapshot = readActiveSnapshot() ?: return
                        val provider = param.args.firstOrNull() as? String ?: LocationManager.GPS_PROVIDER
                        val existing = param.result as? Location
                        param.result = createOrOverwriteLocation(existing, provider, snapshot)
                    }
                }
            )
        }

        runCatching {
            XposedBridge.hookAllMethods(
                lmClass,
                "isProviderEnabled",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (readActiveSnapshot() == null) return
                        val provider = param.args.firstOrNull() as? String ?: return
                        if (provider == LocationManager.GPS_PROVIDER ||
                            provider == LocationManager.NETWORK_PROVIDER ||
                            provider == "fused"
                        ) {
                            param.result = true
                        }
                    }
                }
            )
        }

        runCatching {
            XposedBridge.hookAllMethods(
                lmClass,
                "requestLocationUpdates",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val listener = param.args.firstOrNull { it is LocationListener } ?: return
                        hookLocationListenerClass(listener.javaClass)
                    }
                }
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                XposedBridge.hookAllMethods(
                    lmClass,
                    "getCurrentLocation",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val consumer = param.args.firstOrNull { it is Consumer<*> } ?: return
                            hookLocationConsumerClass(consumer.javaClass)
                        }
                    }
                )
            }
        }
    }

    private fun hookLocationListenerClass(listenerClass: Class<*>) {
        val name = listenerClass.name
        if (!hookedListenerClasses.add(name)) return

        runCatching {
            XposedBridge.hookAllMethods(
                listenerClass,
                "onLocationChanged",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val snapshot = readActiveSnapshot() ?: return
                        if (param.args.isEmpty()) return

                        when (val first = param.args[0]) {
                            is Location -> {
                                param.args[0] = createOrOverwriteLocation(first, first.provider ?: LocationManager.GPS_PROVIDER, snapshot)
                            }
                            is List<*> -> {
                                val updated = first.mapNotNull { item ->
                                    (item as? Location)?.let { loc ->
                                        createOrOverwriteLocation(loc, loc.provider ?: LocationManager.GPS_PROVIDER, snapshot)
                                    }
                                }
                                if (updated.isNotEmpty()) {
                                    param.args[0] = updated
                                }
                            }
                        }
                    }
                }
            )
        }
    }

    private fun hookLocationConsumerClass(consumerClass: Class<*>) {
        val name = consumerClass.name
        if (!hookedConsumerClasses.add(name)) return

        runCatching {
            XposedBridge.hookAllMethods(
                consumerClass,
                "accept",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val snapshot = readActiveSnapshot() ?: return
                        val loc = param.args.firstOrNull() as? Location ?: return
                        param.args[0] = createOrOverwriteLocation(loc, loc.provider ?: LocationManager.GPS_PROVIDER, snapshot)
                    }
                }
            )
        }
    }

    private fun hookSystemLocationService(classLoader: ClassLoader) {
        val serviceCandidates = listOf(
            "com.android.server.location.LocationManagerService",
            "com.android.server.location.provider.LocationProviderManager"
        )
        for (className in serviceCandidates) {
            val cls = XposedHelpers.findClassIfExists(className, classLoader) ?: continue
            listOf("reportLocation", "onReportLocation").forEach { methodName ->
                runCatching {
                    XposedBridge.hookAllMethods(
                        cls,
                        methodName,
                        object : XC_MethodHook() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                val snapshot = readActiveSnapshot() ?: return
                                for (i in param.args.indices) {
                                    val arg = param.args[i]
                                    if (arg is Location) {
                                        param.args[i] = createOrOverwriteLocation(
                                            arg,
                                            arg.provider ?: LocationManager.GPS_PROVIDER,
                                            snapshot
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    private fun hookGmsLocationApis(classLoader: ClassLoader) {
        // 1. LocationResult (getLastLocation / getLocations)
        val resultClass = XposedHelpers.findClassIfExists("com.google.android.gms.location.LocationResult", classLoader)
        if (resultClass != null) {
            runCatching {
                XposedBridge.hookAllMethods(
                    resultClass,
                    "getLastLocation",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val snapshot = readActiveSnapshot() ?: return
                            val loc = param.result as? Location
                            param.result = createOrOverwriteLocation(loc, "fused", snapshot)
                        }
                    }
                )
            }
            runCatching {
                XposedBridge.hookAllMethods(
                    resultClass,
                    "getLocations",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val snapshot = readActiveSnapshot() ?: return
                            val original = param.result as? List<*> ?: return
                            val modified = original.mapNotNull { item ->
                                (item as? Location)?.let { createOrOverwriteLocation(it, "fused", snapshot) }
                            }
                            if (modified.isNotEmpty()) {
                                param.result = modified
                            }
                        }
                    }
                )
            }
        }

        // 2. FusedLocationProviderClient & GMS internal implementations
        val gmsClientClasses = listOf(
            "com.google.android.gms.location.FusedLocationProviderClient",
            "com.google.android.gms.internal.location.zzbp",
            "com.google.android.gms.internal.location.zzbg",
            "com.google.android.gms.internal.location.zzbi"
        )
        for (clsName in gmsClientClasses) {
            val clientClass = XposedHelpers.findClassIfExists(clsName, classLoader) ?: continue
            runCatching {
                XposedBridge.hookAllMethods(
                    clientClass,
                    "requestLocationUpdates",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            for (arg in param.args) {
                                if (arg != null && isLocationCallbackInstance(arg.javaClass)) {
                                    hookGmsLocationCallbackClass(arg.javaClass)
                                }
                            }
                        }
                    }
                )
            }
            listOf("getLastLocation", "getCurrentLocation").forEach { taskMethod ->
                runCatching {
                    XposedBridge.hookAllMethods(
                        clientClass,
                        taskMethod,
                        object : XC_MethodHook() {
                            override fun afterHookedMethod(param: MethodHookParam) {
                                val task = param.result ?: return
                                hookGmsTaskClass(task.javaClass)
                            }
                        }
                    )
                }
            }
        }
    }

    private fun implementsInterface(clazz: Class<*>, targetName: String): Boolean {
        var current: Class<*>? = clazz
        while (current != null) {
            if (current.interfaces.any { it.name == targetName }) return true
            current = current.superclass
        }
        return false
    }

    private fun hookGmsTaskClass(taskClass: Class<*>) {
        val name = taskClass.name
        if (!hookedCallbackClasses.add("task:$name")) return

        runCatching {
            XposedBridge.hookAllMethods(
                taskClass,
                "addOnSuccessListener",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val listener = param.args.firstOrNull { arg ->
                            arg != null && implementsInterface(
                                arg.javaClass,
                                "com.google.android.gms.tasks.OnSuccessListener"
                            )
                        } ?: return
                        hookGmsSuccessListenerClass(listener.javaClass)
                    }
                }
            )
        }
        runCatching {
            XposedBridge.hookAllMethods(
                taskClass,
                "getResult",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val snapshot = readActiveSnapshot() ?: return
                        val loc = param.result as? Location ?: return
                        param.result = createOrOverwriteLocation(loc, "fused", snapshot)
                    }
                }
            )
        }
    }

    private fun hookGmsSuccessListenerClass(listenerClass: Class<*>) {
        val name = listenerClass.name
        if (!hookedCallbackClasses.add("success:$name")) return

        runCatching {
            XposedBridge.hookAllMethods(
                listenerClass,
                "onSuccess",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val snapshot = readActiveSnapshot() ?: return
                        val loc = param.args.firstOrNull() as? Location ?: return
                        param.args[0] = createOrOverwriteLocation(loc, "fused", snapshot)
                    }
                }
            )
        }
    }

    private fun isLocationCallbackInstance(clazz: Class<*>): Boolean {
        var current: Class<*>? = clazz
        while (current != null) {
            if (current.name == "com.google.android.gms.location.LocationCallback") return true
            current = current.superclass
        }
        return false
    }

    private fun hookGmsLocationCallbackClass(callbackClass: Class<*>) {
        val name = callbackClass.name
        if (!hookedCallbackClasses.add(name)) return

        runCatching {
            XposedBridge.hookAllMethods(
                callbackClass,
                "onLocationResult",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val snapshot = readActiveSnapshot() ?: return
                        val result = param.args.firstOrNull() ?: return
                        val locations = runCatching {
                            XposedHelpers.callMethod(result, "getLocations") as? List<*>
                        }.getOrNull() ?: return

                        val updated = locations.mapNotNull { item ->
                            (item as? Location)?.let { createOrOverwriteLocation(it, "fused", snapshot) }
                        }
                        if (updated.isNotEmpty()) {
                            runCatching {
                                val newResult = XposedHelpers.callStaticMethod(
                                    result.javaClass,
                                    "create",
                                    updated
                                )
                                if (newResult != null) {
                                    param.args[0] = newResult
                                }
                            }
                        }
                    }
                }
            )
        }
    }

    private fun getOrInitPrefs(): XSharedPreferences {
        cachedPrefs?.let { return it }
        val prefs = XSharedPreferences(MODULE_PACKAGE, XposedStateBridge.PREFS_NAME).apply {
            makeWorldReadable()
        }
        cachedPrefs = prefs
        return prefs
    }

    private fun readActiveSnapshot(): XposedSpoofSnapshot? {
        return runCatching {
            val prefs = getOrInitPrefs()
            if (prefs.hasFileChanged()) {
                prefs.reload()
            }
            if (!prefs.getBoolean(XposedStateBridge.KEY_IS_ACTIVE, false)) {
                return null
            }
            val latBits = prefs.getLong(XposedStateBridge.KEY_LAT_BITS, 0L)
            val lngBits = prefs.getLong(XposedStateBridge.KEY_LNG_BITS, 0L)
            val altBits = prefs.getLong(
                XposedStateBridge.KEY_ALT_BITS,
                java.lang.Double.doubleToRawLongBits(960.0)
            )
            if (latBits == 0L && lngBits == 0L) return null

            XposedSpoofSnapshot(
                isActive = true,
                latitude = java.lang.Double.longBitsToDouble(latBits),
                longitude = java.lang.Double.longBitsToDouble(lngBits),
                altitude = java.lang.Double.longBitsToDouble(altBits),
                bearing = prefs.getFloat(XposedStateBridge.KEY_BEARING, 0f),
                speedMps = prefs.getFloat(XposedStateBridge.KEY_SPEED_MPS, 0f),
                accuracy = prefs.getFloat(XposedStateBridge.KEY_ACCURACY, 3.0f),
                jitterEnabled = prefs.getBoolean(XposedStateBridge.KEY_JITTER, true),
                updatedAtMs = prefs.getLong(XposedStateBridge.KEY_UPDATED_AT, 0L)
            )
        }.getOrNull()
    }

    private fun createOrOverwriteLocation(
        original: Location?,
        provider: String,
        snapshot: XposedSpoofSnapshot
    ): Location {
        val loc = if (original != null) Location(original) else Location(provider)
        val (lat, lng) = if (snapshot.jitterEnabled && snapshot.speedMps <= 0.1f) {
            applySubtleJitter(snapshot.latitude, snapshot.longitude)
        } else {
            snapshot.latitude to snapshot.longitude
        }

        val safeAccuracy = snapshot.accuracy.coerceIn(1.5f, 25.0f)
        loc.provider = provider
        loc.latitude = lat
        loc.longitude = lng
        loc.altitude = snapshot.altitude
        loc.bearing = snapshot.bearing
        loc.speed = snapshot.speedMps
        loc.accuracy = safeAccuracy
        loc.time = System.currentTimeMillis()
        loc.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            loc.verticalAccuracyMeters = (safeAccuracy * 0.85f).coerceAtLeast(2.0f)
            loc.speedAccuracyMetersPerSecond = if (snapshot.speedMps > 0.1f) 0.45f else 0.25f
            loc.bearingAccuracyDegrees = if (snapshot.speedMps > 0.1f) 5.0f else 12.0f
        }

        // Limpia extras sospechosos y flags de mock dentro del objeto Location
        val cleanExtras = loc.extras?.let { Bundle(it) }
        if (cleanExtras != null) {
            SUSPICIOUS_EXTRA_KEYS.forEach { key -> cleanExtras.remove(key) }
            loc.extras = cleanExtras
        }
        runCatching {
            XposedHelpers.callMethod(loc, "setIsFromMockProvider", false)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                XposedHelpers.callMethod(loc, "setMock", false)
            }
        }
        return loc
    }

    private fun applySubtleJitter(lat: Double, lng: Double): Pair<Double, Double> {
        val offsetMeters = 0.6
        val dLat = Random.nextDouble(-offsetMeters, offsetMeters) / 111111.0
        val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.01)
        val dLng = Random.nextDouble(-offsetMeters, offsetMeters) / (111111.0 * cosLat)
        return (lat + dLat) to (lng + dLng)
    }
}
