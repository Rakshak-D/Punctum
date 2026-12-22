package io.activitytape.widget.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.activitytape.widget.domain.*
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.channels.awaitClose
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.LocalDate

object SnapshotJson {
    fun encode(s: Snapshot): String {
        val cs = JSONArray(); s.commits.forEach { cs.put(JSONObject().put("s", it.sha).put("r", it.repo).put("m", it.message).put("u", it.url).put("t", it.epochMs)) }
        val rs = JSONArray(); s.repos.forEach { rs.put(JSONObject().put("n", it.fullName).put("l", it.language).put("d", it.description).put("p", it.pushedMs).put("s", it.stars)) }
        val o = JSONObject().put("v", 2).put("login", s.login).put("fetched", s.fetchedMs).put("coverage", s.coverageStart.toString())
            .put("reposFetched", s.reposFetchedMs).put("learningStale", s.learningStale)
            .put("partial", s.partial).put("end", s.coverageEnd.toString()).put("commits", cs).put("repos", rs)
        o.put("samples", JSONArray(s.sampledDays.map { it.toString() })).put("pullsStale", s.pullsStale)
        s.historyFloor?.let { o.put("floor", it.toString()) }
        s.pulls?.let { o.put("pulls", JSONObject().put("open", it.open).put("merged30", it.merged30)) }
        s.learning?.let { l ->
            val items = JSONArray(); l.items.forEach { items.put(JSONObject().put("k", it.kind).put("t", it.title).put("d", it.difficulty).put("c", it.category).put("u", it.url).put("at", it.solvedMs)) }
            o.put("learning", JSONObject().put("repo", l.repo).put("generated", l.generatedMs).put("items", items))
        }
        return o.toString()
    }

    fun decode(raw: String): Snapshot {
        val o = JSONObject(raw); require(o.getInt("v") == 2)
        val ca = o.getJSONArray("commits"); val commits = ArrayList<Commit>(ca.length())
        for (i in 0 until ca.length()) ca.getJSONObject(i).let { commits += Commit(it.getString("s"), it.getString("r"), it.getString("m"), it.getString("u"), it.getLong("t")) }
        val ra = o.getJSONArray("repos"); val repos = ArrayList<RepoMeta>()
        for (i in 0 until ra.length()) ra.getJSONObject(i).let { repos += RepoMeta(it.getString("n"), it.getString("l"), it.getString("d"), it.getLong("p"), it.getInt("s")) }
        val learning = o.optJSONObject("learning")?.let { l ->
            val a = l.getJSONArray("items"); val items = ArrayList<LearningItem>()
            for (i in 0 until a.length()) a.getJSONObject(i).let { items += LearningItem(it.getString("k"), it.getString("t"), it.getString("d"), it.getString("c"), it.getString("u"), it.getLong("at")) }
            Learning(l.getString("repo"), l.getLong("generated"), items)
        }
        val start = LocalDate.parse(o.getString("coverage")); val partial = o.optBoolean("partial")
        // Files from before verified intervals existed: a partial sync verified nothing, any other verified up to its own day.
        val end = o.optString("end").takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
            ?: if (partial) start.minusDays(1) else Ist.day(o.getLong("fetched"))
        val samples = o.optJSONArray("samples")?.let { a -> List(a.length()) { LocalDate.parse(a.getString(it)) }.toSet() }
            ?: if (partial) commits.map { it.day }.filter { it == start.minusDays(1) || it > end }.toSet() else emptySet()
        require(Settings.validLogin(o.getString("login")))
        return Snapshot(o.getString("login"), o.getLong("fetched"), commits.distinctBy { it.key }.sortedByDescending { it.epochMs }, start,
            o.optJSONObject("pulls")?.let { Pulls(it.getInt("open"), it.getInt("merged30")) }, repos, learning, partial,
            o.optLong("reposFetched"), o.optBoolean("learningStale"), end, o.optString("floor").takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
            samples, o.optBoolean("pullsStale"))
    }
}

data class Prefs(val login: String, val theme: String, val stock: String, val haptics: Boolean, val sound: Boolean, val learningRepo: String, val syncHours: Int, val hidden: Set<String>)

/** User choices. Small, synchronous, and observable through SharedPreferences. */
class Settings(private val p: SharedPreferences) {
    /** The GitHub account being read. Empty until the person chooses one. */
    var login: String
        get() = p.getString("login", "") ?: ""
        set(v) { p.edit { putString("login", v) } }
    val revision: Long get() = p.getLong("revision", 0L)

    /** A queued request belongs to exactly one account and cache generation, even across restarts. */
    fun invalidate(login: String?, learningRepo: String?) {
        val selections = p.all.keys.filter { it.startsWith("wday") }
        p.edit(commit = true) {
            putLong("revision", revision + 1)
            if (learningRepo == null) selections.forEach { remove(it) }
            if (login != null) {
                putString("login", login)
                remove("hidden_repos")
                putString("learning_repo", "")
            }
            if (learningRepo != null) putString("learning_repo", learningRepo.trim())
            remove("last_error")
            remove("last_error_kind")
        }
    }

    val hasLogin: Boolean get() = p.contains("login")
    /** "system" | "light" | "dark" */
    var theme: String get() = p.getString("theme", "system") ?: "system"; set(v) { p.edit { putString("theme", v) } }
    /**
     * The paper: "month" for one that changes on the first, a stock's id to stay on it, or "wallpaper". Versions before 3 kept
     * a palette instead. Its colours are gone, but someone who had picked the wallpaper's keeps those.
     */
    var stock: String
        get() = p.getString("stock", null) ?: if (p.getString("palette", null) == "wallpaper") "wallpaper" else "month"
        set(v) { p.edit { putString("stock", v) } }
    var sound: Boolean get() = p.getBoolean("sound", true); set(v) { p.edit { putBoolean("sound", v) } }
    var haptics: Boolean get() = p.getBoolean("haptics", true); set(v) { p.edit { putBoolean("haptics", v) } }
    /** Name of a repository holding a Deep-ML `progress.json`. Empty (the default) means its problems are not read. */
    var learningRepo: String get() = p.getString("learning_repo", "") ?: ""; set(v) { p.edit { putString("learning_repo", v.trim()) } }
    val hasLearningRepo: Boolean get() = p.contains("learning_repo")
    /** Hours between background syncs; 0 = manual only. */
    var syncHours: Int get() = p.getInt("sync_hours", 2); set(v) { p.edit { putInt("sync_hours", v) } }
    // The widget and worker share this process. A previous process cannot still be syncing.
    // Ignore the legacy syncing_until preference, including on in-place upgrades.
    @Volatile var syncingUntil: Long = 0L
    var lastError: String get() = p.getString("last_error", "") ?: ""; set(v) { p.edit { putString("last_error", v) } }
    var lastErrorKind: String get() = p.getString("last_error_kind", "") ?: ""; set(v) { p.edit { putString("last_error_kind", v) } }
    /** Repositories (owner/name, lower-case) excluded from every statistic, in the app and on the widget. */
    var hiddenRepos: Set<String>
        get() = p.getStringSet("hidden_repos", emptySet()) ?: emptySet()
        set(v) { p.edit { putStringSet("hidden_repos", v.toSet()) } }

    fun prefs() = Prefs(login, theme, stock, haptics, sound, learningRepo, syncHours, hiddenRepos)

    /** Emits the current preferences, then again after every change. */
    fun changes(): kotlinx.coroutines.flow.Flow<Prefs> = kotlinx.coroutines.flow.callbackFlow {
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            // Sync bookkeeping keys change constantly and must not recompose the UI.
            if (key != null && (key.startsWith("wday") || key.startsWith("last_error"))) return@OnSharedPreferenceChangeListener
            trySend(prefs())
        }
        p.registerOnSharedPreferenceChangeListener(l); trySend(prefs())
        awaitClose { p.unregisterOnSharedPreferenceChangeListener(l) }
    }.conflate()

    fun widgetDay(id: Int): LocalDate? = p.getString("wday_$id", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    fun widgetDaySetAt(id: Int): Long = p.getLong("wdayat_$id", 0L)
    fun setWidgetDay(id: Int, d: LocalDate?, nowMs: Long) {
        p.edit { if (d == null) { remove("wday_$id"); remove("wdayat_$id") } else { putString("wday_$id", d.toString()); putLong("wdayat_$id", nowMs) } }
    }
    fun forget(id: Int) { p.edit { remove("wday_$id").remove("wdayat_$id") } }
    companion object { fun validLogin(s: String) = s.matches(Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?")) && !s.contains("--") }
}

/** Atomic file persistence of the single current snapshot, with an in-memory copy. */
class SnapshotStore(private val dir: File) {
    private val file = File(dir, "snapshot.json")
    private val backup = File(dir, "snapshot.json.bak")
    private fun decode(f: File) = if (f.isFile) runCatching { SnapshotJson.decode(f.readText()) }.getOrNull() else null
    private var validPrimary = false
    @Volatile private var cached: Snapshot? = null
    @Volatile private var cachedStamp = -1L

    @Synchronized fun read(login: String): Snapshot? {
        val stamp = if (file.exists()) file.lastModified() * 31 + file.length() else -2L
        if (stamp != cachedStamp) {
            val primary = decode(file)
            validPrimary = primary != null
            cached = primary ?: decode(backup)
            cachedStamp = stamp
        }
        return cached?.takeIf { it.login.equals(login, true) }
    }

    /** Whatever is on disk, whoever it belongs to. For installs that predate the account being a stored choice. */
    @Synchronized fun onDisk(): Snapshot? = decode(file) ?: decode(backup)

    @Synchronized fun write(s: Snapshot) {
        dir.mkdirs()
        val tmp = File(dir, "snapshot.json.tmp")
        tmp.outputStream().use {
            it.write(SnapshotJson.encode(s).toByteArray())
            it.fd.sync()
        }
        read(s.login)
        if (validPrimary && cached?.login.equals(s.login, true)) {
            val copy = File(dir, "snapshot.json.bak.tmp")
            file.copyTo(copy, overwrite = true)
            Files.move(copy.toPath(), backup.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        }
        Files.move(tmp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        validPrimary = true
        cached = s; cachedStamp = file.lastModified() * 31 + file.length()
    }

    @Synchronized fun clear() {
        listOf(file, backup, File(dir, "snapshot.json.tmp"), File(dir, "snapshot.json.bak.tmp")).forEach {
            Files.deleteIfExists(it.toPath())
        }
        cached = null
        validPrimary = false
        cachedStamp = -2L
    }
}

/**
 * The points a person has marked, by account. They are the only thing in Punctum that GitHub does not already hold, so they
 * live in their own file: refreshing, clearing the cache or changing the account never touches them.
 */
class PointStore(private val dir: File) {
    private val file = File(dir, "points.json")
    private val backup = File(dir, "points.json.bak")
    private var all: MutableMap<String, MutableMap<LocalDate, Point>>? = null

    private fun decode(f: File): MutableMap<String, MutableMap<LocalDate, Point>>? = if (!f.isFile) null else runCatching {
        val o = JSONObject(f.readText()); require(o.getInt("v") == 1)
        val accounts = o.getJSONObject("accounts"); val out = HashMap<String, MutableMap<LocalDate, Point>>()
        for (login in accounts.keys()) {
            val a = accounts.getJSONArray(login); val points = HashMap<LocalDate, Point>()
            for (i in 0 until a.length()) a.getJSONObject(i).let {
                val d = LocalDate.parse(it.getString("day"))
                points[d] = Point(d, it.getString("s"), it.getString("r"), it.getString("m"), it.getString("u"), it.getLong("t"), it.optString("why"))
            }
            out[login] = points
        }
        out
    }.getOrNull()

    private fun load() = all ?: (decode(file) ?: decode(backup) ?: HashMap()).also { all = it }

    @Synchronized fun read(login: String): Map<LocalDate, Point> = load()[login.lowercase()]?.toMap().orEmpty()

    /** Marks a day's point, replacing the one it had. */
    @Synchronized fun put(login: String, point: Point) { load().getOrPut(login.lowercase()) { HashMap() }[point.day] = point; save() }
    @Synchronized fun remove(login: String, day: LocalDate) { if (load()[login.lowercase()]?.remove(day) != null) save() }

    /** What was said about commits that are no longer the point, for as long as the app is running. */
    private val said = HashMap<String, String>()

    /**
     * Makes [c] the point of its day, or takes the mark back if it already is. A reason belongs to the commit it was written
     * about, so another commit starts without one; but a slip of the finger is put right by touching the first ring again.
     */
    @Synchronized fun toggle(login: String, c: Commit) {
        val had = load()[login.lowercase()]?.get(c.day)
        if (had != null && had.note.isNotEmpty()) said["${login.lowercase()}/${had.key}"] = had.note
        if (had?.key == c.key) remove(login, c.day) else put(login, Point.of(c, said["${login.lowercase()}/${c.key}"].orEmpty()))
    }

    @Synchronized fun say(login: String, day: LocalDate, why: String) {
        val p = load()[login.lowercase()]?.get(day) ?: return
        said.remove("${login.lowercase()}/${p.key}"); put(login, p.copy(note = why))
    }

    private fun save() {
        val accounts = JSONObject()
        for ((login, points) in load()) accounts.put(login, JSONArray().also { a -> points.values.sortedBy { it.day }.forEach {
            a.put(JSONObject().put("day", it.day.toString()).put("s", it.sha).put("r", it.repo).put("m", it.message).put("u", it.url).put("t", it.epochMs).put("why", it.note))
        } })
        dir.mkdirs()
        val tmp = File(dir, "points.json.tmp")
        tmp.outputStream().use { it.write(JSONObject().put("v", 1).put("accounts", accounts).toString().toByteArray()); it.fd.sync() }
        // Only a file that still reads becomes the backup, so one bad write can never cost both copies.
        if (decode(file) != null) {
            val copy = File(dir, "points.json.bak.tmp")
            file.copyTo(copy, overwrite = true)
            Files.move(copy.toPath(), backup.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } else if (file.isFile) file.copyTo(File(dir, "points.json.unread"), overwrite = true)   // not understood is not the same as worthless
        Files.move(tmp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }
}
