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
            .put("partial", s.partial).put("commits", cs).put("repos", rs)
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
        return Snapshot(o.getString("login"), o.getLong("fetched"), commits.distinctBy { it.key }.sortedByDescending { it.epochMs }, LocalDate.parse(o.getString("coverage")),
            o.optJSONObject("pulls")?.let { Pulls(it.getInt("open"), it.getInt("merged30")) }, repos, learning, o.optBoolean("partial"),
            o.optLong("reposFetched"), o.optBoolean("learningStale"))
    }
}

data class Prefs(val login: String, val theme: String, val palette: String, val haptics: Boolean, val learningRepo: String, val syncHours: Int, val hidden: Set<String>)

/** User choices. Small, synchronous, and observable through SharedPreferences. */
class Settings(private val p: SharedPreferences) {
    var login: String
        get() = p.getString("login", DEFAULT_LOGIN) ?: DEFAULT_LOGIN
        set(v) { p.edit { putString("login", v) } }
    /** "system" | "light" | "dark" */
    var theme: String get() = p.getString("theme", "system") ?: "system"; set(v) { p.edit { putString("theme", v) } }
    /** "wallpaper" | "ember" | "signal" | "moss" | "orchid" */
    var palette: String get() = p.getString("palette", "wallpaper") ?: "wallpaper"; set(v) { p.edit { putString("palette", v) } }
    var haptics: Boolean get() = p.getBoolean("haptics", true); set(v) { p.edit { putBoolean("haptics", v) } }
    var learningRepo: String get() = p.getString("learning_repo", "deep-ml") ?: "deep-ml"; set(v) { p.edit { putString("learning_repo", v.trim()) } }
    /** Hours between background syncs; 0 = manual only. */
    var syncHours: Int get() = p.getInt("sync_hours", 2); set(v) { p.edit { putInt("sync_hours", v) } }
    /** Sync state shared with widgets (they may run in a cold process). */
    var syncingUntil: Long get() = p.getLong("syncing_until", 0L); set(v) { p.edit { putLong("syncing_until", v) } }
    var lastError: String get() = p.getString("last_error", "") ?: ""; set(v) { p.edit { putString("last_error", v) } }
    var lastErrorKind: String get() = p.getString("last_error_kind", "") ?: ""; set(v) { p.edit { putString("last_error_kind", v) } }
    /** Repositories (owner/name, lower-case) excluded from every statistic, in the app and on the widget. */
    var hiddenRepos: Set<String>
        get() = p.getStringSet("hidden_repos", emptySet()) ?: emptySet()
        set(v) { p.edit { putStringSet("hidden_repos", v.toSet()) } }

    fun prefs() = Prefs(login, theme, palette, haptics, learningRepo, syncHours, hiddenRepos)

    /** Emits the current preferences, then again after every change. */
    fun changes(): kotlinx.coroutines.flow.Flow<Prefs> = kotlinx.coroutines.flow.callbackFlow {
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            // Sync bookkeeping keys change constantly and must not recompose the UI.
            if (key != null && (key.startsWith("wday") || key == "syncing_until" || key.startsWith("last_error") || key == "bf_cov")) return@OnSharedPreferenceChangeListener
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
    companion object { const val DEFAULT_LOGIN = "Rakshak-D"; fun validLogin(s: String) = s.matches(Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?")) && !s.contains("--") }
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
