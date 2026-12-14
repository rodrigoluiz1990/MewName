package com.mewname.app.domain

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.floor
import kotlin.math.sqrt

internal data class RaidMove(val id: String, val type: String, val special: Boolean = false)
internal data class RaidPokemon(val id: String, val types: List<String>, val attack: Int, val defense: Int,
    val stamina: Int, val fast: List<String>, val charged: List<String>, val elite: List<String>, val dex: Int = 0)
internal data class RaidCounter(val id: String, val fast: RaidMove, val charged: RaidMove, val estimator: Double)
internal data class RaidReport(val bossId: String, val tier: String, val level: Int, val fetchedAt: Long,
    val fast: List<String>, val charged: List<String>, val counters: List<RaidCounter>)
/** Range for teams comparable to the displayed counters, not a guaranteed group size. */
internal fun raidTrainerRange(estimators: List<Double>): IntRange? {
    val counts = estimators.filter { it.isFinite() && it > 0 && it <= Int.MAX_VALUE.toDouble() }
        .map { kotlin.math.ceil(it).toInt().coerceAtLeast(1) }
    return if (counts.isEmpty()) null else counts.min()..counts.max()
}

internal data class RaidChoice(val id: String, val tier: String)
internal fun raidTier(id: String, catalog: List<RaidChoice>): String = catalog.filter { it.id == id }.map { it.tier }.distinct().singleOrNull()
    ?: when { id.contains("_SHADOW") -> "RAID_LEVEL_5_SHADOW"; id.contains("_MEGA") || id.endsWith("_PRIMAL") -> "RAID_LEVEL_MEGA"; else -> "RAID_LEVEL_5" }
internal data class RaidMetadata(val pokemon: Map<String, RaidPokemon>, val moves: Map<String, String>) {
    // Index once per immutable metadata snapshot; do not normalize the complete
    // Pokemon catalog for every form/name lookup.
    private val normalizedIndex by lazy {
        pokemon.values.groupBy { raidKey(it.id).split(' ').sorted().joinToString(" ") }
    }
    fun resolve(name: String): RaidPokemon? {
        pokemon[name]?.let { return it }
        val key = raidKey(name)
        val matches = normalizedIndex[key.split(' ').sorted().joinToString(" ")].orEmpty()
        return matches.singleOrNull() ?: when (key) {
            "zacian coroado" -> pokemon["ZACIAN_CROWNED_SWORD_FORM"]
            "zamazenta coroado" -> pokemon["ZAMAZENTA_CROWNED_SHIELD_FORM"]
            "zacian" -> pokemon["ZACIAN_HERO_FORM"]
            "zamazenta" -> pokemon["ZAMAZENTA_HERO_FORM"]
            else -> null
        }
    }
    fun move(id: String, owner: RaidPokemon? = null) = RaidMove(id, moves[id].orEmpty().ifBlank { if (id == "OMINOUS_WIND_PLUS") "Ghost" else "" }, id in owner?.elite.orEmpty())
}
/** Enhanced move IDs keep their own identity; only their display name uses the base translation. */
internal fun raidMoveLabel(id: String, names: Map<String, String>): String {
    names[raidKey(id)]?.let { return it }
    if (id.endsWith("_PLUS")) {
        names[raidKey(id.removeSuffix("_PLUS"))]?.let { return "$it+" }
    }
    return raidName(id.removeSuffix("_FAST"))
}
internal fun raidKey(value: String) = catalogText(value.replace("_FORM", "").replace("_FAST", ""))
internal fun raidName(id: String) = id.removeSuffix("_FORM").split('_').joinToString(" ") { it.lowercase().replaceFirstChar(Char::titlecase) }
internal fun raidStrings(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optString(it).takeIf { s -> s.isNotBlank() && s != "null" } }
internal fun raidCp(p: RaidPokemon, iv: Int, boosted: Boolean): Int {
    val cpm = if (boosted) 0.667934000492096 else 0.597400009632110
    return floor((p.attack + iv) * sqrt((p.defense + iv).toDouble()) * sqrt((p.stamina + iv).toDouble()) * cpm * cpm / 10).toInt().coerceAtLeast(10)
}
internal fun raidWeather(types: List<String>): List<String> = types.mapNotNull { when(it) {
    "Grass", "Ground", "Fire" -> "sunny"
    "Water", "Electric", "Bug" -> "rain"
    "Normal", "Rock" -> "partly"
    "Fairy", "Fighting", "Poison" -> "cloudy"
    "Flying", "Dragon", "Psychic" -> "wind"
    "Steel", "Ice" -> "snow"
    "Dark", "Ghost" -> "fog"
    else -> null
} }.distinct()
internal fun raidCaptureId(id: String): String? = when {
    id.contains("_MEGA") -> id.substringBefore("_MEGA")
    id.endsWith("_PRIMAL") -> id.removeSuffix("_PRIMAL")
    id == "ZACIAN_CROWNED_SWORD_FORM" -> "ZACIAN_HERO_FORM"
    id == "ZAMAZENTA_CROWNED_SHIELD_FORM" -> "ZAMAZENTA_HERO_FORM"
    id == "NECROZMA_DUSK_MANE_FORM" || id == "NECROZMA_DAWN_WINGS_FORM" -> "NECROZMA"
    id.endsWith("_SHADOW_FORM") -> id.removeSuffix("_SHADOW_FORM")
    else -> id
}

internal object RaidJson {
    fun metadata(json: JSONObject): RaidMetadata {
        val moves = json.getJSONArray("moves")
        val mons = json.getJSONArray("pokemon")
        fun type(v: String) = v.removePrefix("POKEMON_TYPE_").lowercase().replaceFirstChar(Char::titlecase)
        return RaidMetadata((0 until mons.length()).associate { i ->
            val p = mons.getJSONObject(i); val stats = p.getJSONObject("stats"); val id = p.getString("id")
            id to RaidPokemon(id, raidStrings(p.optJSONArray("types")).map(::type), stats.getInt("baseAttack"),
                stats.getInt("baseDefense"), stats.getInt("baseStamina"), raidStrings(p.optJSONArray("fast")),
                raidStrings(p.optJSONArray("charged")).filterNot { it in setOf("RETURN", "FRUSTRATION") }, raidStrings(p.optJSONArray("elite")), p.optInt("dex"))
        }, (0 until moves.length()).associate { i -> moves.getJSONObject(i).let { it.getString("id") to type(it.getString("type")) } })
    }
    fun report(raw: JSONObject, id: String, tier: String, level: Int, meta: RaidMetadata): RaidReport {
        val boss = raw.getJSONArray("attackers").getJSONObject(0)
        // Pokebattler returns GIRATINA for an explicit Altered-form request.
        // Keep the requested ID in the report/cache; Origin and Shadow are not aliases.
        fun canonicalBoss(value: String) = if (value == "GIRATINA_ALTERED_FORM") "GIRATINA" else value
        require(canonicalBoss(boss.getString("pokemonId")) == canonicalBoss(id) && boss.getString("boss") == tier) {
            "Unexpected raid response: requested $id/$tier, received ${boss.optString("pokemonId")}/${boss.optString("boss")}"
        }
        val variants = boss.getJSONArray("byMove")
        val counters = boss.getJSONObject("randomMove").getJSONArray("defenders")
        val rows = (0 until counters.length()).mapNotNull { i ->
            val c = counters.getJSONObject(i); val cid = c.getString("pokemonId")
            val choices = c.getJSONArray("byMove")
            val best = (0 until choices.length()).map { choices.getJSONObject(it) }.filter {
                val v = it.optJSONObject("result")?.optDouble("estimator", Double.NaN) ?: Double.NaN
                v.isFinite() && v > 0
            }.minByOrNull { it.getJSONObject("result").getDouble("estimator") } ?: return@mapNotNull null
            if (cid !in meta.pokemon) return@mapNotNull null
            RaidCounter(cid, meta.move(best.getString("move1"), meta.pokemon[cid]), meta.move(best.getString("move2"), meta.pokemon[cid]),
                best.getJSONObject("result").getDouble("estimator"))
        }.sortedBy { it.estimator }.distinctBy { it.id }.take(12)
        require(rows.isNotEmpty()) { "No usable counters" }
        return RaidReport(id, tier, level, System.currentTimeMillis(), (0 until variants.length()).map { variants.getJSONObject(it).getString("move1") }.distinct(),
            (0 until variants.length()).map { variants.getJSONObject(it).getString("move2") }.distinct(), rows)
    }
    fun encode(r: RaidReport): JSONObject = JSONObject().put("bossId", r.bossId).put("tier", r.tier).put("level", r.level).put("fetchedAt", r.fetchedAt)
        .put("fast", JSONArray(r.fast)).put("charged", JSONArray(r.charged)).put("counters", JSONArray(r.counters.map { c ->
            JSONObject().put("id", c.id).put("fast", c.fast.id).put("charged", c.charged.id).put("estimator", c.estimator)
        }))
    fun decode(j: JSONObject, meta: RaidMetadata): RaidReport {
        val a = j.getJSONArray("counters")
        return RaidReport(j.getString("bossId"), j.getString("tier"), j.getInt("level"), j.getLong("fetchedAt"),
            raidStrings(j.getJSONArray("fast")), raidStrings(j.getJSONArray("charged")), (0 until a.length()).map { i ->
                val c = a.getJSONObject(i); val id = c.getString("id")
                RaidCounter(id, meta.move(c.getString("fast"), meta.pokemon[id]), meta.move(c.getString("charged"), meta.pokemon[id]), c.getDouble("estimator"))
            })
    }
}

internal class RaidCounterRepository(private val context: Context) {
    private val directory = File(context.filesDir, "raid-counters-v1")
    fun metadata(): RaidMetadata = synchronized(lock) {
        shared ?: RaidJson.metadata(runCatching { JSONObject(AtomicFile(File(directory,"metadata.json")).openRead().bufferedReader().use { it.readText() }) }.getOrNull()
            ?: JSONObject(context.assets.open("raids/metadata.json").bufferedReader().use { it.readText() })).also { shared = it }
    }
    private fun file(id: String, tier: String, level: Int): File {
        require(id.matches(Regex("[A-Z0-9_]+")) && tier.matches(Regex("[A-Z0-9_]+")) && level in listOf(20, 40, 50))
        return File(directory, "${id}_${tier}_${level}.json")
    }
    fun cached(id: String, tier: String, level: Int): RaidReport? = runCatching {
        val text = synchronized(writeLock) { AtomicFile(file(id,tier,level)).openRead().bufferedReader().use { it.readText() } }
        RaidJson.decode(JSONObject(text), metadata()).also { require(it.bossId == id && it.tier == tier && it.level == level) }
    }.getOrNull()
    /** Discover persisted reports without relying on the live catalog or process memory. */
    fun cachedChoices(): List<RaidChoice> = synchronized(writeLock) {
        val files = directory.listFiles().orEmpty()
            .filter { it.name.endsWith(".json") && "_RAID_LEVEL_" in it.name }
            .sortedBy { it.name }
        val signature = files.map { Triple(it.name, it.lastModified(), it.length()) }
        val key = directory.absolutePath
        choiceIndexes[key]?.takeIf { it.first == signature }?.let { return@synchronized it.second }
        val choices = files.mapNotNull { file -> runCatching {
            val json = AtomicFile(file).openRead().bufferedReader().use { JSONObject(it.readText()) }
            val id = json.getString("bossId"); val tier = json.getString("tier"); val level = json.getInt("level")
            require(file.name == this.file(id, tier, level).name)
            if (level !in listOf(40, 50)) return@runCatching null
            RaidJson.decode(json, metadata()).takeIf { it.counters.isNotEmpty() }?.let { RaidChoice(id, tier) }
        }.getOrNull() }.distinct()
        choiceIndexes[key] = signature to choices
        choices
    }

    /** Simulator entries before the schedule filter; only an on-screen boss name may select from them. */
    private fun unscheduledCatalog(): List<RaidChoice> = runCatching {
        raidCatalogChoices(requireNotNull(storedCatalog()), saved = false)
    }.getOrDefault(emptyList())

    fun resolveBoss(name: String, screenText: String, detectedLevel: Int?): RaidBossResolver.Result =
        RaidBossResolver.resolve(name, screenText, metadata(), runCatching { catalog() }.getOrDefault(emptyList()),
            detectedLevel, if (detectedLevel == null) (savedCatalog() + cachedChoices()).distinct()
            else (unscheduledCatalog() + savedCatalog() + cachedChoices()).distinct())

    fun preferredLevel(): Int = context.getSharedPreferences("raid_counter_preferences", Context.MODE_PRIVATE)
        .getInt("level", 40).takeIf { it == 40 || it == 50 } ?: 40

    fun initialLevel(id: String, tier: String): Int {
        val preferred = preferredLevel()
        return if (cached(id, tier, preferred) != null) preferred
        else listOf(40, 50).firstOrNull { cached(id, tier, it) != null } ?: preferred
    }

    fun setPreferredLevel(level: Int) {
        require(level == 40 || level == 50)
        context.getSharedPreferences("raid_counter_preferences", Context.MODE_PRIVATE).edit().putInt("level", level).apply()
    }

    fun refresh(id: String, tier: String, level: Int): RaidReport {
        file(id,tier,level) // Validate path segments before network access.
        val started = android.os.SystemClock.elapsedRealtime()
        try {
            val report = RaidJson.report(get(counterPath(id,tier,level)), id,tier,level,metadata())
            write(file(id,tier,level), RaidJson.encode(report)); return report
        } finally {
            android.util.Log.d("RaidReadTiming", "refresh boss=$id tier=$tier level=$level: ${android.os.SystemClock.elapsedRealtime() - started}ms")
        }
    }
    fun catalogNeedsRefresh(): Boolean = runCatching {
        val cached = JSONObject(AtomicFile(File(directory, "catalog.json")).openRead().bufferedReader().use { it.readText() })
        val calendar = CalendarRepository(context).cached(java.time.LocalDate.now().year)
        screenCacheExpired(cached.optLong("mewnameFetchedAt"), RAID_CATALOG_MAX_AGE) ||
            calendar == null || screenCacheExpired(calendar.fetchedAt, RAID_CATALOG_MAX_AGE)
    }.getOrDefault(true)

    /**
     * catalog.json parsed once per version on disk: each raid read used to parse it twice (catalog and
     * savedCatalog), and Max battles twice more. Read-only for callers.
     */
    private fun storedCatalog(): JSONObject? {
        val target = File(directory, "catalog.json")
        storedCatalogCache?.takeIf { it.first == target.lastModified() to target.length() }?.let { return it.second }
        return runCatching { JSONObject(AtomicFile(target).openRead().bufferedReader().use { it.readText() }) }.getOrNull()
            ?.also { storedCatalogCache = (target.lastModified() to target.length()) to it }
    }

    fun catalog(refresh: Boolean = false): List<RaidChoice> {
        val target = File(directory, "catalog.json")
        val raw = if (refresh) get("raids") else storedCatalog() ?: return emptyList()
        val entries = raidCatalogChoices(raw, saved = false)
        require(entries.isNotEmpty()); if (refresh) write(target,raw.put("mewnameFetchedAt", System.currentTimeMillis()))
        val now = java.time.LocalDateTime.now()
        val calendarRepository = CalendarRepository(context)
        val calendar = if (refresh) calendarRepository.refresh(now.year) else calendarRepository.cached(now.year)
        return scheduledRaidChoices(entries, calendar?.events.orEmpty(), now)
    }
    fun savedCatalog(): List<RaidChoice> = runCatching {
        raidCatalogChoices(requireNotNull(storedCatalog()), saved = true)
    }.getOrDefault(emptyList())
    fun updateMetadata() {
        val all = get("pokemon").getJSONArray("pokemon")
        val allMoves = get("moves").getJSONArray("move")
        val root = JSONObject().put("fetchedAt",System.currentTimeMillis())
        root.put("pokemon",JSONArray((0 until all.length()).map { i ->
            val p=all.getJSONObject(i)
            JSONObject().put("id",p.getString("pokemonId")).put("types",JSONArray(listOf(p.optString("type"),p.optString("type2")).filter { it.isNotBlank() }))
                .put("stats",p.getJSONObject("stats")).put("fast",p.optJSONArray("quickMoves") ?: JSONArray())
                .put("charged",p.optJSONArray("cinematicMoves") ?: JSONArray())
                .put("elite",JSONArray(raidStrings(p.optJSONArray("eliteQuickMove"))+raidStrings(p.optJSONArray("eliteCinematicMove"))))
                .put("dex",p.optJSONObject("pokedex")?.optInt("pokemonNum") ?: 0)
        }))
        root.put("moves",JSONArray((0 until allMoves.length()).map { i -> val m=allMoves.getJSONObject(i)
            JSONObject().put("id",m.getString("moveId")).put("type",m.getString("type")) }))
        val parsed=RaidJson.metadata(root); require(parsed.pokemon.isNotEmpty() && parsed.moves.isNotEmpty())
        write(File(directory,"metadata.json"),root)
        synchronized(lock) { shared=parsed }
    }
    fun image(id: String): String? = synchronized(lock) {
        if (resolvedImages.containsKey(id)) return@synchronized resolvedImages[id]
        val catalog = spriteCatalog ?: PersonalCollectionImages(context.applicationContext).also { spriteCatalog = it }
        val url = catalog.raidUrl(id) ?: run {
            val map = images ?: JSONObject(context.assets.open("raids/images.json").bufferedReader().use { it.readText() })
                .also { images = it }
            map.optString(id).takeIf { it.isNotBlank() }?.let { "https://static.pokebattler.com/assets/pokemon/256/$it" }
        }
        resolvedImages[id] = url
        url
    }
    private fun write(file: File, data: JSONObject) = synchronized(writeLock) {
        choiceIndexes.remove(directory.absolutePath)
        directory.mkdirs(); val atomic = AtomicFile(file); val stream = atomic.startWrite()
        try { stream.write(data.toString().toByteArray(Charsets.UTF_8)); atomic.finishWrite(stream) }
        catch(e: Exception) { atomic.failWrite(stream); throw e }
    }
    internal fun get(path: String): JSONObject {
        val connection = URL("https://fight.pokebattler.com/$path").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 12000; connection.readTimeout = 25000
            require(connection.responseCode == 200)
            require(connection.contentType.orEmpty().contains("json")) { "Unexpected response" }
            val bytes = connection.inputStream.use { it.readBytesLimited(10 * 1024 * 1024) }
            return JSONObject(String(bytes, Charsets.UTF_8))
        } finally { connection.disconnect() }
    }
    companion object {
        private var spriteCatalog: PersonalCollectionImages? = null
        private val resolvedImages = mutableMapOf<String, String?>()
        private val lock = Any(); private val writeLock = Any(); private var shared: RaidMetadata? = null; private var images: JSONObject? = null
        @Volatile private var storedCatalogCache: Pair<Pair<Long, Long>, JSONObject>? = null
        private val choiceIndexes = object : LinkedHashMap<String, Pair<List<Triple<String, Long, Long>>, List<RaidChoice>>>(4, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<List<Triple<String, Long, Long>>, List<RaidChoice>>>?) = size > 4
        }
        fun counterPath(id: String, tier: String, level: Int) = "raids/defenders/$id/levels/$tier/attackers/levels/$level/strategies/CINEMATIC_ATTACK_WHEN_POSSIBLE/DEFENSE_RANDOM_MC?sort=ESTIMATOR&weatherCondition=NO_WEATHER&dodgeStrategy=DODGE_REACTION_TIME&aggregation=AVERAGE&includeLegendary=true&includeMegas=true&includeShadow=true"
    }
}
private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
    while (true) { val count = read(buffer); if(count < 0) break; require(out.size() + count <= limit); out.write(buffer,0,count) }
    return out.toByteArray()
}

/** LEGACY is historical; FUTURE and UNSET are not records of past raids. */
internal fun raidCatalogChoices(raw: JSONObject, saved: Boolean, now: Long = System.currentTimeMillis()): List<RaidChoice> {
    val tiers = raw.getJSONArray("tiers")
    return (0 until tiers.length()).flatMap { index ->
        val tier = tiers.getJSONObject(index)
        val id = tier.getString("tier")
        val type = tier.optString("type")
        if ((type != "RAID_TYPE_RAID" && !type.contains("MAX")) ||
            "FUTURE" in id || "UNSET" in id || ("LEGACY" in id) != saved) emptyList()
        else {
            val raids = tier.getJSONArray("raids")
            (0 until raids.length()).mapNotNull {
                val raid = raids.getJSONObject(it)
                val start = raid.optLong("startDate", 0L)
                val end = raid.optLong("endDate", 0L)
                // Future encounters can be embedded in ordinary tiers, not only *_FUTURE.
                if (!saved && ((start > now) || (end > 0 && end <= now) ||
                    (raid.optBoolean("upcoming") && start <= 0))) null
                else RaidChoice(raid.getString("pokemonId"), id.removeSuffix("_LEGACY"))
            }
        }
    }.distinct()
}