package dev.freedive

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

// The graph is evidence for the planner. It cannot execute an action or supply an approval.
internal class PipLearning(
    context: Context,
    private val model: ModelSession,
    private val goal: String,
    private val teach: Boolean = false
) {
    private val library = PipLibrary(context)
    private val revision = library.revision
    private val collect = teach || library.learning
    private val paused = library.pausedApps
    private val share = PipLibrary.sharedWith(model)
    private val own = context.packageName
    private val packages = context.packageManager
    private val samples = mutableListOf<Pair<PipTool.Touch, PipRoute>>()
    private val resources = mutableMapOf<String, InstalledApp?>()
    private val maps by lazy { library.routes.groupBy { it.app } }
    private val notes by lazy {
        library.skills.filter { it.enabled && it.valid() }.map { it to it.relevance(goal) }
            .filter { it.second > 0 }.sortedByDescending { it.second }.take(3).map { it.first.hint() }
    }
    private var ended = false

    private fun active() = !ended && (collect || share) && revision == library.revision &&
        ModelSession.current === model && model.access != ScreenAccess.GOAL && !ChatTasks.privateMode

    fun hints(rows: PipRows?, effect: PipEffect?): JSONObject? {
        if (!active()) return null
        observe(effect)
        if (!share || !PipLibrary.sharedWith(model)) return null
        val paths = rows?.let(::paths).orEmpty()
        if (notes.isEmpty() && paths.isEmpty()) return null
        return JSONObject().apply {
            if (notes.isNotEmpty()) put("skills", JSONArray(notes))
            if (paths.isNotEmpty()) put("pastNavigation", JSONArray(paths))
        }
    }

    fun finish(status: ExchangeStatus, effect: PipEffect?) {
        if (!active() || !collect || status == ExchangeStatus.INTERRUPTED) return
        observe(effect)
        ended = true
        if (samples.isEmpty()) return
        val steps = samples.map { it.second }
        if (teach) {
            if (status == ExchangeStatus.COMPLETE) library.suggest(steps)
        } else library.record(steps, status == ExchangeStatus.COMPLETE)
    }

    private fun app(screen: ControlScreen): InstalledApp? {
        val name = screen.packageName
        if (name in paused || !controlApp(name, own)) return null
        if (name !in resources) resources[name] = try {
            @Suppress("DEPRECATION")
            val updated = packages.getPackageInfo(name, 0).lastUpdateTime
            InstalledApp(name, updated, packages.getResourcesForApplication(name))
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: RuntimeException) {
            null
        }
        return resources[name]
    }

    private fun observe(effect: PipEffect?) {
        if (!collect || effect == null) return
        val tap = effect.action as? PipTool.Touch ?: return
        // Reconciliation replaces a pending observation instead of counting it twice.
        samples.removeAll { it.first === tap }
        val before = effect.before ?: return
        val after = effect.after
        val subject = effect.subject ?: return
        if (tap.hold || tap.anchor != null || before.packageName != after.packageName ||
            effect.pixels != null || !subject.routeButton()) return
        val app = app(before) ?: return
        val source = app.page(before) ?: return
        val name = source.buttons[subject] ?: return
        val result = app.page(after) ?: return
        if (!effect.observed && !effect.expanded && result.key != source.key) return
        val newIds = result.ids - source.ids
        val destination = (newIds.ifEmpty { result.ids }).take(3).joinToString(", ") { it.idWords() }
        samples.add(tap to PipRoute(before.packageName, app.version, source.key, name, result.key, destination))
    }

    private fun paths(rows: PipRows): List<JSONObject> {
        val candidates = maps[rows.screen.packageName] ?: return emptyList()
        val app = app(rows.screen) ?: return emptyList()
        val page = app.page(rows.screen) ?: return emptyList()
        val current = page.buttons.mapNotNull { (button, name) -> rows.id(button)?.let { name to it } }.toMap()
        val sameBuild = candidates.filter { it.version == app.version }
        return PipRoutes.paths(sameBuild, page.key, current.keys)
            .sortedByDescending { path -> path.last().destination.split(' ', ',').count {
                it.length > 2 && goal.contains(it, ignoreCase = true)
            } }.take(5).map { path ->
                JSONObject().put("currentId", current.getValue(path.first().control))
                    .put("then", JSONArray(path.drop(1).map { it.control.idWords() }))
                    .put("reached", path.last().destination)
                    .put("checks", path.minOf { it.streak })
            }
    }
}

private fun ControlTarget.routeButton() = visibleName && !editor && !visualOnly && !selected &&
    !draggable && !checkable && !scrollable && !mayChangeState() && canPress(PipMode.ACT, false)

private data class RoutePage(
    val key: String,
    val ids: Set<String>,
    val buttons: Map<ControlTarget, String>
)

private val resourceName = Regex("[a-zA-Z_][a-zA-Z_0-9]{0,59}")

private class InstalledApp(private val app: String, val version: Long, private val assets: Resources) {
    private val verified = mutableMapOf<String, Boolean>()

    // A web view can invent an accessibility ID. Require the installed app's actual resource table.
    @SuppressLint("DiscouragedApi")
    private fun declared(name: String) = verified.getOrPut(name) {
        try {
            val id = assets.getIdentifier(name, "id", app)
            id != 0 && assets.getResourceName(id) == "$app:id/$name"
        } catch (_: RuntimeException) {
            false
        }
    }

    fun page(screen: ControlScreen): RoutePage? {
        if (screen.requiresPerson() || screen.masks.isNotEmpty() || screen.editorSizes.any { it > 0 }) return null
        val controls = screen.targets.mapNotNull { item ->
            if (!item.available || item.listRow != null || screen.cellOf(item) != null) return@mapNotNull null
            val id = item.node.viewId ?: return@mapNotNull null
            if (!id.startsWith("$app:id/")) return@mapNotNull null
            val name = id.substringAfter('/')
            if (!resourceName.matches(name) || privateControl(name) || !declared(name)) return@mapNotNull null
            item to name
        }.groupBy { it.second }.filterValues { it.size == 1 }.mapValues { it.value.first().first }
        if (controls.isEmpty()) return null
        val ids = controls.keys.sorted()
        val signature = ids.joinToString("|") { name ->
            val item = controls.getValue(name)
            "$name,${item.clickable},${item.selected},${item.editor},${item.scrollable}"
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
        val buttons = controls.filterValues { it.routeButton() }.entries.associate { it.value to it.key }
        val selected = controls.filterValues { it.selected }.keys
        return RoutePage(Base64.encodeToString(hash, Base64.NO_WRAP), selected + ids, buttons)
    }
}
