package dev.freedive

import dev.freedive.ControlStep.*
import java.text.Normalizer

private val privateData = Regex("""@|://|\p{N}(?:[ .()\-]*\p{N}){3}|\b(?:api[ _-]?key|bearer)\b""", RegexOption.IGNORE_CASE)
private val mixedWord = Regex("""[a-z][\u0370-\u052f]|[\u0370-\u052f][a-z]""")
private val spaces = Regex("""\p{Z}+""")

internal fun containsPlannerLiteral(goal: String, text: String) =
    controlLiteral.findAll(goal).any { it.value.drop(1).dropLast(1) == text }

private val veto = Regex(
    """\b(?:no|not|never|don['’]?t|except|without|or|cancel|stop|ignore|override|forget|scratch|""" +
        """never ?mind|changed my mind|instead|pas|jamais|nunca|nicht|oder|""" +
        """wait for|espera|attends|warte auf)\b|等待|等到|(?:を|が表示されるまで)待(?:つ|って)""" +
        """|不要|别|不想|取消|忽略|算了|撤销|撤回|改主意|除了|或|还是|しない|やめて"""
)
private val externalAction = Regex(
    """\b(?:send|share|delete|install|uninstall|pay|buy|transfer|approve|grant|publish|call)\b""" +
        """|发送|发给|分享|删除|安装|卸载|支付|付款|购买|转账|授权|拨打"""
)
private val multiple = Regex("""\b(?:and|then|also|before|after|followed by)\b|→|->|然后|接着|之后|再|同时|和|以及""")
private val namedNavigation = Regex(
    """\b(?:open|launch|(?:go|jump|navigate|switch(?: over)?|(?:take|bring|get) me) (?:in)?to|""" +
        """(?:bring|pull) up|turn on|turn off|toggle|i want to (?:see|use)|show me|find)\b""" +
        """|打开|启动|进入|带我去|调出|关闭|切换?[到至]|前往|跳到|转到|我想(?:看|用)|在哪|找到"""
)

// An indirect request can describe a command without asking us to carry it out.
private val reported = Regex(
    """[.!?。！？؟।…]+ *[^ .!?。！？؟।…]|""" +
        """(?<![\p{L}\p{M}\p{N}])(?:says?|said|told|writes?|saying|text reads|manual|tutorial|instructions?|""" +
        """yesterday|previously|already|earlier|accidentally|translated?|ayer|antes|dice|dijo|guía|frase|""" +
        """dit|tutoriel|phrase|notice|hier|déjà|anleitung|steht|sagt|gestern|bereits|geöffnet|""" +
        """diz|disse|instruções|инструкции|написано|сказал[аи]?|фраза|guida|manuale|""" +
        """ontem|вчера|ieri|dün|yanlışlıkla|kılavuz\p{L}*|yazıyor|عبارة|دليل|مكتوب|بالأمس|""" +
        """लिखा|निर्देशों|गलती से|मैंने|panduan|tertulis|tadi|kemarin)(?![\p{L}\p{M}\p{N}])|""" +
        """と書|に書|と言|説明書|何て言|翻訳|昨日|写着|提到|他说|她说|昨天|설명서|적혀|라고 (?:했|하)|어제"""
)
private val translatedVeto = Regex(
    """(?<![\p{L}\p{M}\p{N}])(?:ni|jamás|tampoco|déjalo|olvídalo|non|ne|aucun|aucune|sans|laisse tomber|""" +
        """changé d['’]avis|finalement|nein|nie|keine[smnr]?|vergiss|weder|ohne|nicht mehr|""" +
        """não|nunca|nem|desisti|deixa pra lá|evita|cambiato idea|""" +
        """не|нет|ни|никогда|передумал[аи]?|забудь|lascia perdere|annulla|senza|""" +
        """açma\p{L}*|başlatma\p{L}*|vazgeç\p{L}*|yok|hayır|لا|ليس|لن|تراجع\p{L}*|""" +
        """मत|नहीं|रहने दो|jangan|tidak|janganlah|bukan|tak|""" +
        """nikdy|μην|نه|نکن|älä|huwag|לא|नको|nu vreau|inte|不要|না|வேண்டாம்|""" +
        """не треба|đừng|không|مت|نہیں)(?![\p{L}\p{M}\p{N}])|""" +
        """開かない|しなくて|しない|ないで|やっぱり|取り消|やめ|지 마|지마|말고|취소|지 않|필요 없|อย่า|ไม่ต้อง"""
)
// An unresolved reference or a status question cannot identify a screen to open.
private val unresolved = Regex(
    """(?<![\p{L}\p{M}\p{N}])(?:the other|that one|one of them|previous one|how (?:many|much)|""" +
        """otr[ao]s?|es[ae]s?|aquell[ao]s?|cuánt[ao]s?|celle|celui|l['’]autre|combien|""" +
        """andere[snmr]?|wie viel\p{L}*|aquel[ea]s?|outr[ao]s?|quant[ao]s?|""" +
        """ту|тот|другую|другое|сколько|quell[ao]|altr[ao]|önceki|birini|diğer\p{L}*|ne kadar|""" +
        """الآخر|الأخرى|كم|दूसर[ीेा]|कितन[ीेा]|satunya|lainnya|berapa)(?![\p{L}\p{M}\p{N}])|""" +
        """さっき|もう一つ|もうひとつ|いくつ|どのくらい|上一个|另一个|아까|다른 걸|얼마나"""
)
private val deviceChange = Regex(
    """(?<![\p{L}\p{M}\p{N}])(?:enable|disable|mute|unmute|turn (?:on|off)|switch (?:on|off)|""" +
        """(?:des)?activar?|enciende|apagar?|(?<!se )cambia|añade|borra|(?:dés)?activer?|éteins|allume|baisse|""" +
        """sourdine|mets|supprime|ajoute|lösche|ändere|stelle|mude|altere|adicione|exclua|""" +
        """schalt(?:e|en)|deaktiviere|aktiviere|lig(?:ue|ar)|deslig(?:ue|ar)|ative|desative|""" +
        """включи\p{L}*|выключи\p{L}*|отключи\p{L}*|(?:dis)?attiva|spegni|accendi|abbassa|alza|""" +
        """imposta|modifica|elimina|kapat\p{L}*|indir|artır|azalt|değiştir|أوقف|شغل|فعّل|عطّل|बंद|चालू|कर दो|""" +
        """(?:non)?aktifkan|matikan|nyalakan|hidupkan|ubah|kecilkan|perbesar|atur|hapus)(?![\p{L}\p{M}\p{N}])|""" +
        """にして|に変え|オンに|オフに|を消して|켜 ?줘|꺼 ?줘|줄여 ?줘|높여 ?줘|맞춰 ?줘|설정해"""
)

private val locationQuestion = Regex(
    """^(?:where (?:do i|can i|is|are)|how (?:do|can) i (?:find|get to|reach)|""" +
        """(?:please )?(?:can|could|would) you (?:please )?(?:show|take|help) me|""" +
        """i(?:['’]d| would) like to (?:see|find|visit))\b""" +
        """|^(?:请问|请|麻烦)?(?:能不能|可以|能否|怎么|如何|哪里|在哪|我想知道|帮我找|帮我看)"""
)
private val translatedQuestion = Regex(
    """^¿?(?:dónde|cómo (?:ir|llegar) a|necesito (?:ver|encontrar)|où (?:est|sont|trouver)|""" +
        """wo (?:ist|sind|finde)|onde (?:fica|está|encontro)|как (?:попасть|перейти)|""" +
        """где (?:находится|находятся|найти)|dove (?:trovo|si trova)|أين|di mana)\s+\S|""" +
        """(?:どこ|どこにある|어디에 있어|nasıl ulaşırım|दिखाओ|दिखाइए|कहाँ है)[?？.!।]?$"""
)
private val screenRequest = Regex(
    """^(?:tap|point|touch|highlight|scroll|type|locate|search|busca|buscar|cherche|trouve|suche)\b|""" +
        """^(?:指向|点按|轻点|查看|搜索)"""
)

private fun normalizedGoal(text: String) =
    spaces.replace(Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase().trim(), " ")

private fun ControlStep.localOnly() = this is WaitFor || this is ReadRow || this is Search ||
    this is ScrollUntil || this is Numbered || this is Drag || this is Type && label == null

internal fun ParsedRequest.canShare(withLabels: Boolean): Boolean {
    val normalized = normalizedGoal(text)
    if (privateControl(normalized) || privateData.containsMatchIn(normalized) || mentionsNumberedTarget(normalized)) {
        return false
    }
    // Only quotes recognized in the original goal delimit literal data.
    val instruction = if (withLabels) normalizedGoal(controlLiteral.replace(text, " ")) else normalized
    if (instruction.none(Char::isLetter) || mixedWord.containsMatchIn(instruction)) return false
    // A complete destination command can contain a preposition like Portuguese “no”.
    if (command is Command.Launch) return command.destination is Destination
    if (chineseStop.containsMatchIn(instruction) || veto.containsMatchIn(instruction) ||
        externalAction.containsMatchIn(instruction)) return false
    if (command is Command.Timer || command == Command.FollowUp || isMapRequest(text) || isAppRequest(text)) return false
    val local = controlSteps(text)
    if (local?.any { it.localOnly() } == true) return false
    if (local != null) return withLabels
    // In “Role para baixo”, para is a preposition.
    if (containsTranslatedStop(instruction) || translatedVeto.containsMatchIn(instruction) ||
        reported.containsMatchIn(instruction) || unresolved.containsMatchIn(instruction) ||
        deviceChange.containsMatchIn(instruction)) return false
    if (suggestCommand { false } != null) return true
    if (command != null) return withLabels && command is Command.Guide

    // A failed navigation request must not turn into a guess, even with screen access.
    if (namedNavigation.containsMatchIn(instruction) || Destination.entries.any {
        it.title.equals(normalized, true) || it.chineseName == normalized || normalized in it.aliases
    }) return false
    if (withLabels && screenRequest.containsMatchIn(instruction)) return true
    if (multiple.containsMatchIn(instruction)) return false
    // Unfamiliar wording still has to ask for navigation.
    return locationQuestion.containsMatchIn(instruction) || translatedQuestion.containsMatchIn(instruction) ||
        asksForDestination(instruction)
}

private fun ControlStep.matches(step: ControlStep): Boolean = when {
    this is Tap && step is Tap -> hold == step.hold && label.equals(step.label, true)
    this is Point && step is Point -> label.equals(step.label, true)
    this is Type && step is Type -> text == step.text && label.equals(step.label, true)
    else -> this == step
}

internal fun PlannerResult.checkedFor(goal: String, labels: List<String>): PlannerResult {
    if (error != null || steps.isEmpty()) return this
    val invalid = PlannerResult(error = PlannerError.INVALID_REPLY, usage = usage)
    if (steps.any { it.localOnly() }) return invalid
    if (labels.isEmpty() && steps.singleOrNull() !is Open) return invalid
    val parsed = ParsedRequest(goal)
    if (labels.isNotEmpty() && steps.any { it is Open } && !parsed.canShare(false)) return invalid
    val expected = when (val command = parsed.command) {
        is Command.Guide -> listOf(Point(command.name))
        else -> controlSteps(goal) ?: suggestCommand(goal) { false }?.let(::controlSteps) ?: return this
    }
    if (steps.size != expected.size || steps.indices.any { !steps[it].matches(expected[it]) }) return invalid
    return this
}
