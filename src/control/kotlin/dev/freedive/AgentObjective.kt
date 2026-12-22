package dev.freedive

import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONArray
import org.json.JSONObject

internal enum class EvidenceKind { APP, VISITED, SELECTED, RESULTS, LATEST, TRANSITION, VISIBLE, CHECKED, UNCHECKED }

internal data class Requirement(
    val goal: String, val check: EvidenceKind?, val value: String?, val status: String = "pending"
) {
    val option: CheckedOption? = when (check) {
        EvidenceKind.CHECKED, EvidenceKind.UNCHECKED -> value?.let { CheckedOption(it, check == EvidenceKind.CHECKED) }
        else -> null
    }
}

internal data class AgentObjective(val title: String, val requirements: List<Requirement>) {
    fun addTo(input: JSONObject) {
        input.put("objective", title)
        input.put("requirements", JSONArray().apply {
            requirements.forEach {
                put(JSONObject().put("goal", it.goal).put("check", it.check?.name?.lowercase())
                    .put("value", it.value).put("status", it.status))
            }
        })
    }
}

private fun JsonReader.description(limit: Int): String {
    require(peek() == JsonToken.STRING)
    return nextString().also { require(it == it.trim() && it.isVisibleValue(limit) && safeReplyText(it)) }
}

private fun JsonReader.requirement(): Requirement {
    var goal: String? = null
    var value: String? = null
    var check: EvidenceKind? = null
    val keys = mutableSetOf<String>()
    beginObject()
    while (hasNext()) {
        val key = nextName()
        require(keys.add(key))
        when (key) {
            "goal" -> goal = description(100)
            "check" -> check = EvidenceKind.valueOf(description(12).uppercase())
            "value" -> value = description(MAX_LABEL)
            // Status always comes from Android, even when a model echoes the previous turn.
            "status" -> require(description(12) in setOf("pending", "completed", "verified", "unverified", "blocked"))
            else -> error("Unknown requirement field")
        }
    }
    endObject()
    require((check == null) == (value == null))
    return Requirement(requireNotNull(goal), check, value)
}

internal fun JsonReader.proposal(first: String, usage: PlannerUsage?, action: () -> AgentAction): PlannerResult {
    var title: String? = null
    var step: AgentAction? = null
    val requirements = mutableListOf<Requirement>()
    val keys = mutableSetOf<String>()
    do {
        val key = if (keys.isEmpty()) first else nextName()
        require(keys.add(key))
        when (key) {
            "objective" -> title = description(180)
            "requirements" -> {
                beginArray()
                while (hasNext()) {
                    require(requirements.size < 8)
                    val requirement = requirement()
                    require(requirements.none { it.goal.equals(requirement.goal, true) })
                    requirements.add(requirement)
                }
                endArray()
            }
            "action" -> step = action()
            else -> error("Unknown proposal field")
        }
    } while (hasNext())
    endObject()
    require(requirements.isNotEmpty())
    return PlannerResult(usage = usage, action = requireNotNull(step),
        objective = AgentObjective(requireNotNull(title), requirements))
}

// Planning notes can only add evidence requirements. They never grant permission to act.
internal class ObjectiveTracker {
    var snapshot: AgentObjective? = null
        private set

    val complete get() = snapshot?.requirements?.all { it.status == "verified" } != false
    private val creditedSearches = mutableSetOf<Pair<EvidenceKind, Any>>()
    private val switches = mutableMapOf<CheckedOption, Pair<SelectionSource, ControlTarget>>()

    fun accept(plan: AgentObjective): Boolean {
        if (plan.requirements.size !in 1..8 || plan.requirements.distinctBy { it.goal.lowercase() }.size != plan.requirements.size)
            return false
        val prior = snapshot
        if (prior == null) {
            snapshot = plan.copy(requirements = plan.requirements.map { it.copy(status = "pending") })
            return true
        }
        if (prior.title != plan.title || prior.requirements.size > plan.requirements.size) return false
        val merged = prior.requirements.zip(plan.requirements).map { (before, next) ->
            if (before.goal != next.goal) return false
            if (before.check == null) next.copy(status = "pending")
            else {
                if (next.check != before.check || next.value != before.value) return false
                before
            }
        }
        // Later observations can add obligations, never remove or reorder the original ones.
        val added = plan.requirements.drop(merged.size).map { it.copy(status = "pending") }
        snapshot = prior.copy(requirements = merged + added)
        return true
    }

    private inline fun update(test: (Requirement) -> String?) {
        val outline = snapshot ?: return
        val updated = outline.requirements.map { item ->
            val status = test(item)
            if (status == null || status == item.status) item else item.copy(status = status)
        }
        if (updated != outline.requirements) snapshot = outline.copy(requirements = updated)
    }

    private fun outstanding(kind: EvidenceKind, value: String) = snapshot?.requirements?.firstOrNull {
        it.status != "verified" && it.check == kind && it.value.equals(value, true)
    }

    fun expectsTransition(label: String) = outstanding(EvidenceKind.TRANSITION, label) != null

    // A single operation supplies at most one receipt, even with repeated button names.
    fun verified(kind: EvidenceKind, value: String) {
        val item = outstanding(kind, value) ?: return
        update { if (it === item) "verified" else null }
    }

    fun verifiedSearch(kind: EvidenceKind, request: PendingSearch) {
        if (outstanding(kind, request.query) != null && creditedSearches.add(kind to request.receipt)) {
            verified(kind, request.query)
        }
    }

    fun confirmed(option: CheckedOption, page: AgentScreen) {
        val kind = if (option.enabled) EvidenceKind.CHECKED else EvidenceKind.UNCHECKED
        val expected = outstanding(kind, option.label)?.option ?: return
        val switch = expected.target(page)?.takeIf { it.checked == option.enabled } ?: return
        switches[expected] = SelectionSource(page.source.windowId, page.source.packageName) to switch
        verified(kind, option.label)
    }

    // Visibility and selection describe the current screen. A past screen cannot establish either.
    fun observe(page: AgentScreen?) {
        if (snapshot == null) return
        val usable = page?.takeUnless { it.source.requiresPerson() }
        update { item ->
            val label = item.value ?: return@update "unverified"
            val present = when (item.check) {
                EvidenceKind.CHECKED, EvidenceKind.UNCHECKED -> {
                    val option = item.option ?: return@update "unverified"
                    val (origin, control) = switches[option] ?: return@update null
                    usable != null && usable.source.packageName == origin.packageName &&
                        usable.source.windowId == origin.windowId && option.target(usable) == control
                }
                EvidenceKind.VISIBLE -> usable != null && usable.evidence(label) &&
                    usable.source.targets.count { it.label.equals(label, true) } == 1
                EvidenceKind.SELECTED -> usable?.selectedControl(label) != null
                else -> return@update null
            }
            when {
                present -> "verified"
                item.status == "verified" -> "unverified"
                else -> null
            }
        }
    }

    fun satisfiedOn(page: AgentScreen?): Boolean {
        observe(page)
        return complete
    }

    fun blocked() = update { if (it.status != "verified") "blocked" else null }
}
