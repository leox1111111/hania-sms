package pl.hania.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class Place(val name: String, val lat: Double, val lon: Double, val address: String?)

/** Pozycja GPS. Metody blokujące – wywoływać poza wątkiem głównym. */
class Locator(private val ctx: Context) {

    private val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    fun granted() = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun enabled() = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)

    @Suppress("MissingPermission", "DEPRECATION")
    fun current(timeoutMs: Long = 15_000): Location? {
        if (!granted()) return null
        val latch = CountDownLatch(1)
        var result: Location? = null
        val main = Handler(Looper.getMainLooper())
        val provider = when {
            Build.VERSION.SDK_INT >= 31 && lm.allProviders.contains(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> LocationManager.NETWORK_PROVIDER
        }
        var listener: LocationListener? = null
        main.post {
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    lm.getCurrentLocation(provider, null, { r -> r.run() }) { loc -> result = loc; latch.countDown() }
                } else {
                    val l = LocationListener { loc -> result = loc; latch.countDown() }
                    listener = l
                    lm.requestSingleUpdate(provider, l, Looper.getMainLooper())
                }
            } catch (e: Exception) { latch.countDown() }
        }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        listener?.let { l -> main.post { try { lm.removeUpdates(l) } catch (_: Exception) {} } }
        return result ?: lastKnown()
    }

    @Suppress("MissingPermission")
    private fun lastKnown(): Location? = try {
        lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
    } catch (_: Exception) { null }

    /** Adres do przeczytania: "ulica Lipowa 5, Łomianki". */
    @Suppress("DEPRECATION")
    fun address(lat: Double, lon: Double): String? {
        try {
            if (Geocoder.isPresent()) {
                val a = Geocoder(ctx, Locale("pl", "PL")).getFromLocation(lat, lon, 1)?.firstOrNull()
                if (a != null && a.thoroughfare != null) {
                    return listOfNotNull(Places.street(a.thoroughfare, a.subThoroughfare), a.locality).joinToString(", ")
                }
            }
        } catch (_: Exception) { }
        return Places.reverse(lat, lon)
    }
}

/** Kierunek, w którym zwrócony jest telefon (stopnie od północy). Blokujące, max ~1 s. */
object Compass {
    fun azimuth(ctx: Context): Float? {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: return null
        val latch = CountDownLatch(1)
        var value: Float? = null
        var count = 0
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val r = FloatArray(9); val o = FloatArray(3)
                SensorManager.getRotationMatrixFromVector(r, e.values)
                SensorManager.getOrientation(r, o)
                value = ((Math.toDegrees(o[0].toDouble()) + 360) % 360).toFloat()
                if (++count >= 5) latch.countDown()
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME, Handler(Looper.getMainLooper()))
        latch.await(1200, TimeUnit.MILLISECONDS)
        sm.unregisterListener(listener)
        return value
    }
}

/** Wyszukiwanie miejsc w OpenStreetMap (bez klucza API). */
object Places {

    private const val UA = "HaniaSMS/1.0 (asystentka glosowa dla osoby slabo widzacej)"
    private val OVERPASS = listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter")

    /** Kategoria po polsku -> (filtry OSM, nazwa do przeczytania). Klucz to początek słowa bez polskich znaków. */
    private val CATEGORIES: List<Triple<List<String>, List<String>, String>> = listOf(
        Triple(listOf("aptek"), listOf("[amenity=pharmacy]"), "apteka"),
        Triple(listOf("bankomat"), listOf("[amenity=atm]"), "bankomat"),
        Triple(listOf("bank"), listOf("[amenity=bank]"), "bank"),
        Triple(listOf("paczkomat"), listOf("[amenity=parcel_locker]"), "paczkomat"),
        Triple(listOf("poczt"), listOf("[amenity=post_office]"), "poczta"),
        Triple(listOf("przystan", "autobus", "tramwaj"), listOf("[highway=bus_stop]", "[railway=tram_stop]"), "przystanek"),
        Triple(listOf("dworz", "pociag", "kolej"), listOf("[railway=station]", "[railway=halt]"), "stacja kolejowa"),
        Triple(listOf("metr"), listOf("[station=subway]"), "stacja metra"),
        Triple(listOf("sklep", "market", "spozywcz", "zakup"), listOf("[shop~\"^(supermarket|convenience|grocery)$\"]"), "sklep"),
        Triple(listOf("piekarn", "chleb", "buleczk"), listOf("[shop=bakery]"), "piekarnia"),
        Triple(listOf("lekarz", "przychodn", "osrodek", "doktor"), listOf("[amenity~\"^(clinic|doctors)$\"]"), "przychodnia"),
        Triple(listOf("szpital"), listOf("[amenity=hospital]"), "szpital"),
        Triple(listOf("kosciol", "kosciel", "zbor"), listOf("[amenity=place_of_worship]"), "kościół"),
        Triple(listOf("stacj", "paliw", "benzyn", "tankow"), listOf("[amenity=fuel]"), "stacja paliw"),
        Triple(listOf("toalet", "wc", "ubikacj"), listOf("[amenity=toilets]"), "toaleta"),
        Triple(listOf("lawk", "laweczk"), listOf("[amenity=bench]"), "ławka"),
        Triple(listOf("kawiarn", "kaw"), listOf("[amenity=cafe]"), "kawiarnia"),
        Triple(listOf("restaurac", "jedzen", "obiad", "bar"), listOf("[amenity~\"^(restaurant|fast_food)$\"]"), "restauracja"),
        Triple(listOf("fryzjer"), listOf("[shop=hairdresser]"), "fryzjer"),
        Triple(listOf("optyk", "okular"), listOf("[shop=optician]"), "optyk"),
        Triple(listOf("polic", "komisariat"), listOf("[amenity=police]"), "policja"),
        Triple(listOf("taxi", "taksowk"), listOf("[amenity=taxi]"), "postój taksówek"),
        Triple(listOf("parking"), listOf("[amenity=parking]"), "parking"),
        Triple(listOf("park"), listOf("[leisure=park]"), "park"),
        Triple(listOf("kwiac"), listOf("[shop=florist]"), "kwiaciarnia"),
        Triple(listOf("drogeri"), listOf("[shop=chemist]"), "drogeria"),
        Triple(listOf("weteryn"), listOf("[amenity=veterinary]"), "weterynarz")
    )

    /** Kolejność listy ma znaczenie: "bankomat" przed "bank", "metra" przed "stacja", "parking" przed "park". */
    fun category(query: String): Pair<List<String>, String>? {
        val words = CommandParser.normalize(query).split(' ').filter { it.isNotEmpty() }
        for (c in CATEGORIES) if (words.any { w -> c.first.any { w.startsWith(it) } }) return c.second to c.third
        return null
    }

    fun street(road: String?, number: String?): String? {
        if (road.isNullOrBlank()) return null
        val low = road.lowercase()
        val prefix = if (listOf("aleja", "al.", "plac", "rondo", "osiedle", "ulica", "ul.", "most", "bulwar").any { low.startsWith(it) }) "" else "ulica "
        return (prefix + road + (number?.let { " $it" } ?: "")).trim()
    }

    private fun http(url: String, post: String? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 25_000
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept-Language", "pl")
        if (post != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(post.toByteArray()) }
        }
        return c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun overpass(body: String): List<Place> {
        val query = "[out:json][timeout:20];($body);out center 40;"
        for (url in OVERPASS) {
            try {
                return parseOverpass(http(url, "data=" + enc(query)))
            } catch (_: Exception) { }
        }
        return emptyList()
    }

    private fun parseOverpass(json: String): List<Place> {
        val arr = JSONObject(json).optJSONArray("elements") ?: return emptyList()
        val out = ArrayList<Place>()
        for (i in 0 until arr.length()) {
            val e = arr.getJSONObject(i)
            val lat = if (e.has("lat")) e.getDouble("lat") else e.optJSONObject("center")?.optDouble("lat") ?: continue
            val lon = if (e.has("lon")) e.getDouble("lon") else e.optJSONObject("center")?.optDouble("lon") ?: continue
            val tags = e.optJSONObject("tags") ?: JSONObject()
            val name = tags.optString("name", "")
            val addr = street(tags.optString("addr:street", "").ifBlank { null }, tags.optString("addr:housenumber", "").ifBlank { null })
            out.add(Place(name, lat, lon, addr))
        }
        return out
    }

    /** Miejsca danej kategorii wokół punktu, najbliższe najpierw. */
    fun nearby(filters: List<String>, lat: Double, lon: Double): List<Place> {
        for (radius in listOf(1500, 5000)) {
            val body = filters.joinToString("") { "nwr$it(around:$radius,$lat,$lon);" }
            val r = overpass(body)
            if (r.isNotEmpty()) return sortByDistance(r, lat, lon).take(5)
        }
        return emptyList()
    }

    /** Szukanie po nazwie (np. "Biedronka", "Lidl") w okolicy. */
    fun byName(text: String, lat: Double, lon: Double): List<Place> {
        val stems = text.split(' ').filter { it.length >= 3 }.map { w ->
            val clean = w.replace(Regex("[^\\p{L}\\p{N}]"), "")
            if (clean.length > 5) clean.dropLast(2) else if (clean.length > 3) clean.dropLast(1) else clean
        }.filter { it.isNotEmpty() }
        if (stems.isEmpty()) return emptyList()
        val regex = stems.joinToString(".*") { Regex.escape(it).replace("\\Q", "").replace("\\E", "") }
        val r = overpass("nwr[\"name\"~\"$regex\",i](around:4000,$lat,$lon);")
        if (r.isNotEmpty()) return sortByDistance(r, lat, lon).take(5)
        return nominatim(text, lat, lon)
    }

    /** Adresy i dalsze miejsca: najpierw w okolicy, potem w całej Polsce. */
    fun nominatim(text: String, lat: Double, lon: Double): List<Place> {
        fun run(extra: String): List<Place> = try {
            val arr = JSONArray(http("https://nominatim.openstreetmap.org/search?format=json&limit=5&addressdetails=1&countrycodes=pl&q=${enc(text)}$extra"))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val a = o.optJSONObject("address")
                val name = o.optString("name", "").ifBlank { o.optString("display_name", "").substringBefore(",") }
                val addr = a?.let { street(it.optString("road", "").ifBlank { null }, it.optString("house_number", "").ifBlank { null }) }
                Place(name, o.getDouble("lat"), o.getDouble("lon"), addr)
            }
        } catch (_: Exception) { emptyList() }
        val box = "&viewbox=${lon - 0.15},${lat + 0.1},${lon + 0.15},${lat - 0.1}&bounded=1"
        val near = run(box)
        return sortByDistance(near.ifEmpty { run("") }, lat, lon)
    }

    fun reverse(lat: Double, lon: Double): String? = try {
        val o = JSONObject(http("https://nominatim.openstreetmap.org/reverse?format=json&lat=$lat&lon=$lon&accept-language=pl"))
        val a = o.getJSONObject("address")
        val town = listOf("city", "town", "village", "suburb").firstNotNullOfOrNull { a.optString(it, "").ifBlank { null } }
        listOfNotNull(street(a.optString("road", "").ifBlank { null }, a.optString("house_number", "").ifBlank { null }), town)
            .joinToString(", ").ifBlank { null }
    } catch (_: Exception) { null }

    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Pair<Float, Float> {
        val r = FloatArray(2)
        Location.distanceBetween(lat1, lon1, lat2, lon2, r)
        return r[0] to ((r[1] + 360f) % 360f)
    }

    private fun sortByDistance(list: List<Place>, lat: Double, lon: Double) =
        list.sortedBy { distance(lat, lon, it.lat, it.lon).first }

    // ---------- słowa ----------

    fun spokenDistance(m: Float): String = when {
        m < 30 -> "tuż obok"
        m < 1000 -> "${((m / 10).roundToInt() * 10)} metrów"
        else -> String.format(Locale("pl", "PL"), "%.1f kilometra", m / 1000f)
    }

    fun cardinal(bearing: Float): String {
        val names = listOf("na północ", "na północny wschód", "na wschód", "na południowy wschód",
            "na południe", "na południowy zachód", "na zachód", "na północny zachód")
        return names[(((bearing + 22.5f) % 360f) / 45f).toInt() % 8]
    }

    /** Kierunek względem tego, gdzie skierowany jest telefon. */
    fun relative(bearing: Float, heading: Float): String {
        val rel = ((bearing - heading) % 360f + 360f) % 360f
        return when {
            rel <= 20 || rel >= 340 -> "prosto przed tobą"
            rel < 60 -> "lekko w prawo"
            rel < 120 -> "po prawej stronie"
            rel < 160 -> "z tyłu po prawej"
            rel < 200 -> "za tobą"
            rel < 240 -> "z tyłu po lewej"
            rel < 300 -> "po lewej stronie"
            else -> "lekko w lewo"
        }
    }
}
