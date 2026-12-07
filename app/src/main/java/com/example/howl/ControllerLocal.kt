package com.example.howl

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import dev.control.contract.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** Excluded from cloud backup/device transfer: URIs, aliases and deadlines are device-local. */
internal object ControllerLocal {
    val store by lazy { HowlApp.context.getSharedPreferences("controller_local", Context.MODE_PRIVATE) }
}

object SleepTimer {
    private val store get() = ControllerLocal.store
    private fun boot() = Settings.Global.getInt(HowlApp.context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    private val timer by lazy {
        DeadlineTimer(SystemClock::elapsedRealtime, store.getInt("minutes", 30),
            DeadlineTimer.restoredDeadline(store.getLong("deadline", 0L), store.getInt("boot", -2), boot()))
    }
    val epoch = AtomicLong()
    private var gainCeiling = 1f
    @Synchronized fun status(): SleepStatus { expireIfDue(); return timer.status() }
    @Synchronized fun deadlineMillis(): Long? = timer.deadlineMillis
    @Synchronized fun beginPlayback() { gainCeiling = 1f }
    @Synchronized fun outputGain(): Float {
        gainCeiling = minOf(gainCeiling, sleepFadeGain(timer.deadlineMillis, SystemClock.elapsedRealtime()))
        return gainCeiling
    }
    @Synchronized fun set(minutes: Int) {
        require(minutes in 0..300)
        // Removing an active fade must not restore full output unexpectedly.
        if (timer.deadlineMillis != null && outputGain() < 1f) {
            gainCeiling = 0f
            epoch.incrementAndGet()
            Player.stopPlayer()
        }
        if (minutes == 0) timer.cancel() else timer.arm(minutes)
        save()
    }
    @Synchronized fun expireIfDue(): Boolean {
        if (!timer.expire()) return false
        gainCeiling = 0f
        epoch.incrementAndGet()
        Player.stopPlayer()
        save()
        return true
    }
    private fun save() {
        store.edit().putInt("minutes", timer.selectedMinutes).putInt("boot", boot())
            .putLong("deadline", timer.deadlineMillis ?: 0L).commit()
    }
}

object RecentFiles {
    private val store get() = ControllerLocal.store
    private val book by lazy {
        RecentFileBook(runCatching { Json.decodeFromString<List<RecentFile>>(store.getString("files", "[]")!!) }
            .getOrDefault(emptyList()), { UUID.randomUUID().toString() }, store.getInt("next_file", 1))
    }
    private val changed = MutableStateFlow(0)
    val changes = changed.asStateFlow()
    fun entries() = book.entries
    fun opened(uri: Uri, name: String, context: Context) {
        // Transient grants can still work this session; later failures are reported explicitly.
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val previous = book.entries.map { it.uri }.toSet()
        book.opened(uri.toString(), name)
        (previous - book.entries.map { it.uri }.toSet()).forEach { release(it) }
        save()
    }
    fun load(id: String): Boolean {
        val entry = book.entries.find { it.id == id } ?: return false
        val loaded = Player.loadFile(Uri.parse(entry.uri), HowlApp.context)
        if (!loaded) { book.unavailable(id); save() }
        return loaded
    }
    fun forget(id: String) {
        val entry = book.entries.find { it.id == id }
        book.forget(id)
        entry?.let { release(it.uri) }
        save()
        WatchControl.engine.revoke()
    }
    fun clear() { book.entries.toList().forEach { forget(it.id) } }
    private fun release(uri: String) { runCatching {
        HowlApp.context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } }
    private fun save() {
        store.edit().putString("files", Json.encodeToString(book.entries)).putInt("next_file", book.nextNumber).commit()
        changed.value++
    }
}

object WatchActivities {
    private fun number(type: ActivityType): Int {
        val store = ControllerLocal.store
        val key = "activity_${type.name}"
        if (!store.contains(key)) {
            val next = store.getInt("next_activity", 1)
            store.edit().putInt(key, next).putInt("next_activity", next + 1).commit()
        }
        return store.getInt(key, 0)
    }
    private fun all(): List<Pair<ActivityType, Int>> = ActivityType.entries.map { it to number(it) }
    fun id(type: ActivityType): String { all(); return "activity-${number(type)}" }
    fun alias(type: ActivityType): String { all(); return "Activity ${number(type)}" }
    fun find(id: String) = all().find { "activity-${it.second}" == id }?.first
    fun items() = all().map { (type, number) -> CatalogItem("activity-$number", "Activity $number",
        if (WatchDisplay.showsNames()) type.displayName.take(80) else null) }
}
