package dev.freedive

internal enum class Decision { DIRECT, REVIEW, MANUAL, MISSING }

// Include combining marks in word boundaries so short verbs like "Sil" only match whole words.
private val consequential = Regex(
    """(?<![\p{L}\p{M}\p{N}])(?:delete|erase|remove|uninstall|install|confirm|approve|allow|grant|authorize|pay|buy|""" +
        """purchase|subscribe|transfer|order|checkout|send|submit|share|post|publish|call|dial|""" +
        """unlock|password|log in|sign in|sign up|accept|agree|reset|factory|continue|ok|yes|""" +
        """eliminar|borrar|pagar|enviar|comprar|supprimer|envoyer|payer|acheter|löschen|senden|bezahlen|""" +
        """elimina|paga|invia|excluir|apagar|șterge|plătește|trimite|smazat|odstranit|zaplatit|odeslat|""" +
        """usuń|zapłać|wyślij|poista|maksa|lähetä|radera|ta bort|betala|skicka|sil|öde|gönder|""" +
        """удалить|оплатить|отправить|видалити|сплатити|надіслати|διαγραφή|πληρωμή|αποστολή|""" +
        """حذف|دفع|إرسال|ارسال|پرداخت|ادائیگی|بھیجیں|מחק|מחיקה|תשלום|שליחה|""" +
        """মুছুন|পেমেন্ট|পাঠান|हटाएं|हटाएँ|भुगतान|भेजें|हटवा|पैसे द्या|पाठवा|நீக்கு|பணம் செலுத்து|அனுப்பு|""" +
        """tanggalin|bayaran|ipadala|hapus|bayar|kirim|padam|hantar|futa|lipa|tuma|""" +
        """xóa|thanh toán|gửi|ลบ|ชำระเงิน|ส่ง)(?![\p{L}\p{M}\p{N}])""" +
        """|删除|移除|清空|卸载|安装|付款|支付|购买|转账|订阅|下单|确认|允许|授权|发送|发布|提交|同意|拨打|""" +
        """重置|解锁|登录|分享|削除|送信|購入|支払い|許可|送る|결제|구매|전송|삭제|보내기""",
    RegexOption.IGNORE_CASE
)

internal val searchLabels = setOf(
    "search", "find", "filter", "搜索", "查找", "筛选", "buscar", "rechercher", "suchen", "検索"
)
private val navigation = searchLabels + setOf("show more", "expand", "collapse", "show less", "展开", "收起")

internal fun ControlScreen.decision(step: ControlStep, model: Boolean, quick: Boolean): Decision {
    val allow = if (model || !quick) Decision.REVIEW else Decision.DIRECT
    when (step) {
        ControlStep.Stop, ControlStep.Inspect -> return Decision.DIRECT
        is ControlStep.ReadRow -> return if (model) Decision.MANUAL else Decision.DIRECT
        is ControlStep.Search, is ControlStep.ScrollUntil -> return Decision.MISSING
        is ControlStep.WaitFor -> return if (model) Decision.MANUAL else Decision.DIRECT
        ControlStep.Home, ControlStep.Recents, is ControlStep.Open -> return allow
        ControlStep.Back -> return Decision.REVIEW
        else -> Unit
    }
    val target = resolve(step) ?: return Decision.MISSING
    if (step.isPoint) return if (model) Decision.REVIEW else Decision.DIRECT
    val targetDecision = if (target.checked != null || target.caption != null) Decision.REVIEW else allow
    if (step is ControlStep.Scroll) return targetDecision
    if (privateControl(target.label) || consequential.containsMatchIn(target.label)) return Decision.MANUAL
    return when (step) {
        is ControlStep.Drag -> if (model || privateControl(step.destination) ||
            consequential.containsMatchIn(step.destination)) Decision.MANUAL else Decision.REVIEW
        is ControlStep.Tap -> if (step.hold || target.label.lowercase() !in navigation) Decision.REVIEW else targetDecision
        is ControlStep.Type -> when {
            privateControl(step.text) || model && step.label == null -> Decision.MANUAL
            step.label != null && target.label.lowercase() in searchLabels && controlLabel(step.text) != null -> targetDecision
            else -> Decision.REVIEW
        }
        else -> Decision.REVIEW
    }
}

internal fun ControlScreen.sameApp(other: ControlScreen) =
    packageName == other.packageName && windowId == other.windowId

// A changing clock or counter is not proof that the preceding action worked.
internal fun ControlScreen.canContinue(step: ControlStep, next: ControlStep, after: ControlScreen): Boolean {
    if (!sameApp(after) || this == after) return false
    if (next is ControlStep.WaitFor) return true
    if (next is ControlStep.Search) return after.searchSteps(next, canOpen = false) != null
    if (resolve(next) == null && after.resolve(next) != null) return true
    val target = resolve(step) ?: return false
    val current = after.targets.singleOrNull { it.node == target.node }
    if (step !is ControlStep.Scroll) {
        return current == null || current.checked != target.checked || current.selected != target.selected
    }
    if (current == null) return false
    if (current.scrollActions != target.scrollActions) return true
    val prefix = target.node.path + "."
    val rows = targets.filter { it.node.path.startsWith(prefix) }
    val moved = after.targets.filter { it.node.path.startsWith(prefix) }.associateBy { it.node }
    return rows.any {
        val visible = moved[it.node]
        visible == null || visible.left != it.left || visible.top != it.top || visible.available != it.available
    }
}

internal enum class LabelMatch { ABSENT, FOUND, UNAVAILABLE }

internal fun ControlScreen.match(step: ControlStep.WaitFor): LabelMatch {
    if (controlLabel(step.label) != step.label) return LabelMatch.UNAVAILABLE
    val key = step.label.lowercase()
    val matches = targets.filter { it.label.lowercase() == key }
    if (matches.isEmpty()) return LabelMatch.ABSENT
    val target = matches.singleOrNull() ?: return LabelMatch.UNAVAILABLE
    return if (target.available && !target.editor) LabelMatch.FOUND else LabelMatch.UNAVAILABLE
}

internal fun ControlScreen.shareableLabels(): List<String> {
    val counts = targets.groupingBy { it.label.lowercase() }.eachCount()
    return targets.filter { target ->
        target.available && target.actionable && !target.draggable && target.caption == null &&
            (!target.editor || target.editable) &&
            controlLabel(target.label) == target.label && counts[target.label.lowercase()] == 1 &&
            !consequential.containsMatchIn(target.label)
    }.map { it.label }.take(PLANNER_MAX_LABELS)
}

internal class VerifiedEntry(val target: ControlTarget, val text: String)

internal class ControlPlan(
    steps: List<ControlStep>,
    val model: Boolean,
    val quick: Boolean,
    val started: Long
) {
    val until = steps.singleOrNull() as? ControlStep.ScrollUntil
    var steps = steps.toList()
        private set
    var entries = emptyList<VerifiedEntry>()
        private set
    var position = 0
        private set
    val current get() = steps[position]
    val last get() = position == steps.lastIndex

    init {
        require(steps.validSequence(model))
        if (until != null) this.steps = List(MAX_STEPS) { ControlStep.Scroll(until.direction) }
    }

    fun prepareSearch(screen: ControlScreen): Boolean {
        val search = current as? ControlStep.Search ?: return true
        val form = screen.searchSteps(search, canOpen = position == 0) ?: return false
        steps = steps.take(position) + form
        return true
    }

    fun valid(now: Long) = now - started in 0 until Session.LIFETIME_MS

    fun waitDeadline(now: Long) = minOf(started + Session.LIFETIME_MS, now + 5_000L)

    fun advance(before: ControlScreen) {
        check(!last)
        val step = current
        if (step is ControlStep.Type) {
            entries = entries + VerifiedEntry(checkNotNull(before.resolve(step)), step.text)
        }
        position++
    }
}
