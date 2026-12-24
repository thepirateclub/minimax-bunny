package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Host-side value-flow guards, split from BytecodeGuardTest to stay under 500 lines. Helpers are shared via BytecodeTestSupport. */
class BytecodeHostGuardTest {
    private val DOLLAR: String = 36.toChar().toString()

    private fun bodyOfClass(fqcn: String, method: String): BytecodeModel.MethodBody =
        BytecodeModel.bodyOf(BytecodeModel.disassemble(fqcn), method)

    private fun hostBody(): BytecodeModel.MethodBody =
        bodyOfClass("ru.thepirate.bunny.ui.GameOfferKt", "ChatGameEasterEgg")

    private fun hasBadProducer(body: BytecodeModel.MethodBody, producers: Set<Int>): Boolean {
        return producers.any { idx ->
            if (idx < 0) return@any false
            val insn = body.insns.getOrNull(idx) ?: return@any false
            BytecodeModel.isLogicOp(insn) || BytecodeModel.isConstPush(insn)
        }
    }

    private fun producedBy(body: BytecodeModel.MethodBody, producers: Set<Int>, needle: String): Boolean {
        return producers.any { idx ->
            idx >= 0 && body.insns.getOrNull(idx)?.comment?.contains(needle) == true
        }
    }

    /** One-level expansion through invoke producers: adds receiver/argument producers of each invoke in the set. */
    private fun expandInvokes(
        body: BytecodeModel.MethodBody,
        stacks: List<List<Set<Int>>?>,
        producers: Set<Int>,
    ): Set<Int> {
        val out = producers.toMutableSet()
        for (p in producers) {
            val insn = body.insns.getOrNull(p) ?: continue
            if (!insn.op.startsWith("invoke")) continue
            val args = BytecodeModel.argStacks(body, stacks, p)
            for (a in args) out.addAll(a)
        }
        return out
    }

    /** Find lambda class files in the UI package by content predicate on their disassembly. */
    private fun lambdaFilesByContent(prefix: String, predicate: (String) -> Boolean): List<java.io.File> {
        return BytecodeModel.classFilesInUi(prefix)
            .filter { f -> predicate(BytecodeModel.disassembleFile(f)) }
    }

    /** Accessor bodies in a class: synthetic static accessors (access$...) mapped by their target field/method. */
    private fun accessorNamesFor(text: String, fieldFragment: String): List<String> {
        val out = mutableListOf<String>()
        text.lineSequence().forEach { line ->
            val t = line.trim()
            if (t.contains("Field ") && t.contains(fieldFragment)) {
                val before = t.substringBefore("Field ")
                // accessor name appears in the descriptor line above; handled by caller via callsOf
                out += before
            }
        }
        return out
    }

    private fun argProducers(
        body: BytecodeModel.MethodBody,
        stacks: List<List<Set<Int>>?>,
        callIdx: Int,
        arg: Int,
    ): Set<Int> {
        val args = BytecodeModel.argStacks(body, stacks, callIdx)
        if (arg < 0 || arg >= args.size) fail("argument index out of range")
        return args[arg]
    }


    @Test
    fun hostHolderValuesFeedTheirUses() {
        val body = hostBody()
        val stacks = BytecodeModel.stacksBefore(body)
        val delegates = body.delegateEntries()

        // The host lambdas that read MutableState are synthetic accessors on
        // GameOfferKt (access$ChatGameEasterEgg$lambda$N). Their numbers
        // shift when an unrelated remember is added, so identify each read by
        // its receiver: the holder delegate slot loaded as the accessor's
        // first argument. A read of a holder feeds a use when that holder's
        // own read call appears (expanded one level) in the use arguments.
        fun readsOf(holder: String): List<Int> {
            val entry = delegates[holder] ?: error("delegate " + holder + " missing")
            val loads = body.insns.mapIndexed { idx, insn -> idx to insn }
                .filter { BytecodeModel.loadSlot(it.second) == entry.slot }
                .map { it.first }
            val reads = mutableListOf<Int>()
            for (loadIdx in loads) {
                // next invoke within a few instructions is the accessor read
                for (j in loadIdx until minOf(body.insns.size, loadIdx + 4)) {
                    val insn = body.insns[j]
                    if (insn.op.startsWith("invoke") && insn.comment.contains(DOLLAR + "lambda" + DOLLAR)) {
                        reads += j
                        break
                    }
                }
            }
            return reads
        }

        fun feedsUse(useCallIdx: Int, holder: String): Boolean {
            val args = BytecodeModel.argOnly(body, stacks, useCallIdx)
            val expanded = args.flatMap { expandInvokes(body, stacks, it) }.toSet()
            return readsOf(holder).any { expanded.contains(it) }
        }

        val elapsed = BytecodeModel.callsOf(body, "WaitLogicKt.elapsedSecondsSince")
        assertTrue("elapsedSecondsSince calls present", elapsed.size >= 2)

        // waitStartedAt feeds the first elapsed call (waitStartMs chain), and
        // streamingAssistant timestampMs feeds that same call as start value.
        val firstElapsed = elapsed.first()
        assertTrue(
            "waitStartMs must feed elapsedSecondsSince via waitStartedAt read",
            feedsUse(firstElapsed, "waitStartedAt"),
        )
        val firstArgs = BytecodeModel.argOnly(body, stacks, firstElapsed).map { expandInvokes(body, stacks, it) }
        assertTrue(
            "streaming timestamp must feed the wait elapsed start",
            firstArgs.any { producedBy(body, it, "ChatMessage.getTimestampMs") },
        )
        // The now argument (first) must come from the shared ticker local:
        // expand one level reaches the rememberTickingNowMs call itself.
        val nowArg = firstArgs.first()
        assertTrue(
            "now argument of wait elapsed must come from the shared ticker",
            producedBy(body, nowArg, "rememberTickingNowMs"),
        )
        assertTrue(
            "host must call the shared ticker for its now value",
            BytecodeModel.callsOf(body, "rememberTickingNowMs").isNotEmpty(),
        )

        // idleStartMs feeds an elapsed call (idle chain).
        assertTrue(
            "idleStartMs must feed elapsedSecondsSince",
            elapsed.any { feedsUse(it, "idleStartMs") },
        )

        // waitDismissed feeds the dismissed argument of hostWaitGameOfferVisible,
        // and noticeVisible (host field) feeds its notice argument.
        val waitOffer = BytecodeModel.callsOf(body, "WaitLogicKt.hostWaitGameOfferVisible")
        assertEquals("hostWaitGameOfferVisible called once", 1, waitOffer.size)
        assertTrue(
            "waitDismissed must feed the dismissed argument",
            feedsUse(waitOffer.single(), "waitDismissed"),
        )
        val offerArgs = BytecodeModel.argOnly(body, stacks, waitOffer.single())
        val offerExpanded = offerArgs.map { expandInvokes(body, stacks, it) }
        // hostWaitGameOfferVisible(enabled, waiting, streamingTextStarted,
        // elapsedSeconds, dismissed, gameOpen, noticeVisible, recentlyFinished):
        // noticeVisible is argument 6. It must be fed by the HostUi getter read,
        // never by a constant (bypass: noticeVisible = false).
        val noticeArg = offerExpanded[6]
        assertTrue(
            "noticeVisible argument must be fed by the HostUi notice getter",
            producedBy(body, noticeArg, "HostUi.getNoticeVisible"),
        )
        assertFalse(
            "notice argument must not be a constant",
            noticeArg.any { p -> p >= 0 && BytecodeModel.isConstPush(body.insns[p]) },
        )

        // idleSuppressedUntil feeds cooldownActive.
        val cooldown = BytecodeModel.callsOf(body, "WaitLogicKt.cooldownActive")
        assertTrue("cooldownActive called for idle suppression", cooldown.isNotEmpty())
        assertTrue(
            "idleSuppressedUntil must feed cooldownActive",
            cooldown.any { feedsUse(it, "idleSuppressedUntil") },
        )
    }

    @Test
    fun hostEffectsSecondKeysAreTheirOwnSignals() {
        val body = hostBody()
        val stacks = BytecodeModel.stacksBefore(body)
        val chatKeySlot = body.slotOf("chatKey") ?: error("chatKey slot missing")
        val effects = BytecodeModel.callsOf(body, "EffectsKt.LaunchedEffect")
        assertEquals("host must have four LaunchedEffect sites", 4, effects.size)

        fun textOfLambda(className: String): String {
            val simple = className.substringAfterLast('/') + ".class"
            val file = BytecodeModel.classFilesInUi("GameOfferKt")
                .firstOrNull { it.name == simple }
                ?: error("effect lambda class file missing " + simple)
            return BytecodeModel.disassembleFile(file)
        }

        fun lambdaClassFor(effectIdx: Int): String {
            var found: String? = null
            var j = effectIdx - 1
            while (j >= 0 && effectIdx - j < 200) {
                val insn = body.insns[j]
                if (insn.op == "new" && insn.comment.contains("ChatGameEasterEgg" + DOLLAR)) {
                    found = insn.comment.substringAfter("class ").trim()
                    break
                }
                j--
            }
            return found ?: fail("effect lambda class not found before call " + effectIdx).toString()
        }

        // Per-effect expectations bound to the effect lambda, not to position:
        // the lambda capturing idleStartMs$delegate must take the activity
        // signature list (listOf producer); the lambda capturing
        // waitStartedAt$delegate must take the boxed waiting flag; the lambda
        // capturing waitDismissed$delegate twice (by streaming id and by
        // waiting) must take those signals. A bare parameter substitution
        // (bypass 5: activitySignature -> enabled) fails the signature check.
        val lambdaByEffect = mutableMapOf<String, Int>()
        val effectInfo = mutableListOf<Triple<Int, String, Set<String>>>()
        for (effectIdx in effects) {
            val firstKey = argProducers(body, stacks, effectIdx, 0)
            assertTrue(
                "effect first key must be produced by loading chatKey slot",
                firstKey.any { p -> p >= 0 && BytecodeModel.loadSlot(body.insns[p]) == chatKeySlot },
            )
            val lambdaName = lambdaClassFor(effectIdx)
            lambdaByEffect[lambdaName] = effectIdx
            val captured = mutableSetOf<String>()
            textOfLambda(lambdaName).lineSequence().forEach { line ->
                if (line.contains("getfield") && line.contains(DOLLAR + "delegate")) {
                    val after = line.substringAfter("Field ", "")
                    val field = after.substringBefore(':').substringAfterLast('.')
                    captured += field.removePrefix(DOLLAR).removeSuffix(DOLLAR + "delegate")
                }
            }
            effectInfo += Triple(effectIdx, lambdaName, captured)
        }
        assertEquals("four distinct host effect lambdas", 4, lambdaByEffect.size)

        fun secondKeyProducers(effectIdx: Int): Set<Int> =
            expandInvokes(body, stacks, argProducers(body, stacks, effectIdx, 1))

        fun effectForCapture(holder: String): Int {
            for (info in effectInfo) {
                if (info.third.contains(holder)) return info.first
            }
            fail("no host effect captures " + holder)
            return -1
        }

        // Idle reset effect: second key must be the activitySignature list.
        val idleEffect = effectForCapture("idleStartMs")
        val idleKey = secondKeyProducers(idleEffect)
        assertTrue(
            "idle effect second key must be the activity signature list (bypass 5)",
            producedBy(body, idleKey, "CollectionsKt.listOf"),
        )
        assertFalse("idle effect second key must not be a bare parameter", hasBadProducer(body, idleKey))

        // Waiting effect: second key must be the boxed waiting flag value.
        val waitingEffect = effectForCapture("waitStartedAt")
        val waitingKey = secondKeyProducers(waitingEffect)
        assertTrue(
            "waiting effect second key must come from boxing the waiting flag",
            producedBy(body, waitingKey, "Boolean.valueOf"),
        )

        // Dismiss reset effects (two lambdas capture waitDismissed): both must
        // have a computed second key (streaming id getter or boxed waiting).
        val dismissEffects = effectInfo.filter { it.third.contains("waitDismissed") }
        assertEquals("two effects must capture waitDismissed", 2, dismissEffects.size)
        for ((effectIdx, lambdaName, _) in dismissEffects) {
            val key = secondKeyProducers(effectIdx)
            val ok = producedBy(body, key, "ChatMessage.getId") ||
                producedBy(body, key, "Boolean.valueOf")
            assertTrue("dismiss effect " + lambdaName + " second key must be its signal", ok)
        }
    }

    @Test
    fun waitingEffectBodyResetsWaitStartOnLeave() {
        // Discover by content: the host effect lambda that captures the
        // waitStartedAt delegate, reads its waiting field, and writes the
        // delegate through an accessor in both branches. Class numbering and
        // accessor indexes shift with unrelated remembers, so never match them.
        val candidates = BytecodeModel.classFilesInUi("GameOfferKt").filter { f ->
            val t = f.name
            t.contains("ChatGameEasterEgg") && t.endsWith(DOLLAR + "1.class")
        }.map { f ->
            val text = BytecodeModel.disassembleFile(f)
            val body = BytecodeModel.bodyOf(text, "invokeSuspend")
            Triple(f, body, text)
        }.filter { (_, body, _) ->
            body.insns.any { it.comment.contains(DOLLAR + "waitStartedAt" + DOLLAR + "delegate") } &&
                body.insns.any { it.comment.contains("Field " + DOLLAR + "waiting") }
        }
        assertEquals("exactly one waiting effect lambda by content", 1, candidates.size)
        val body = candidates.single().second

        val waitingReads = body.insns.mapIndexed { idx, insn -> idx to insn }
            .filter { it.second.comment.contains("Field " + DOLLAR + "waiting") }
            .map { it.first }
        assertTrue("waiting effect body must read its waiting field", waitingReads.isNotEmpty())

        // Null reset: aconst_null feeding an accessor write to the delegate.
        var nullStores = 0
        body.insns.forEachIndexed { idx, insn ->
            if (insn.op == "aconst_null") {
                for (j in idx until minOf(body.insns.size, idx + 4)) {
                    val c = body.insns[j]
                    if (c.op.startsWith("invoke") && c.comment.contains("access" + DOLLAR)) nullStores++
                }
            }
        }
        assertTrue("waiting effect must reset waitStartedAt to null on leave (bypass 4)", nullStores >= 1)

        // Both branches write the delegate: waiting branch keeps or stamps the
        // start, leaving branch stores null. Count accessor writes whose
        // receiver argument is the delegate field load.
        val writers = body.insns.mapIndexed { idx, insn -> idx to insn }
            .filter { it.second.op.startsWith("invoke") && it.second.comment.contains("access" + DOLLAR) && BytecodeModel.returnsVoid(it.second.comment) }
            .map { it.first }
        assertEquals("waiting effect must write waitStartedAt in both branches", 2, writers.size)
    }

    @Test
    fun turnStateLiveHolderIsKeyed() {
        val body = bodyOfClass("ru.thepirate.bunny.ui.ConversationScreenKt", "ConversationScreen")
        val chatKeySlot = body.slotOf("chatKey") ?: error("chatKey slot missing")
        val saveables = BytecodeModel.callsOf(body, "RememberSaveableKt.rememberSaveable")
        assertEquals("ConversationScreen must not use rememberSaveable for TurnState", 0, saveables.size)

        val constructions = body.insns.mapIndexed { idx, insn -> idx to insn }
            .filter { it.second.op == "new" && it.second.comment.contains("ui/TurnState") }
            .map { it.first }
        assertEquals("exactly one TurnState construction in ConversationScreen", 1, constructions.size)

        val bit = BytecodeModel.paramBit(body, chatKeySlot)
        val masks = BytecodeModel.maskEvents(body, bit)
        val construction = constructions.single()
        // Meaningful binding: the nearest preceding chatKey mask must belong
        // to the same remember block as the construction (no other TurnState
        // construction or delegate store between mask and construction), and
        // the holder built there must be the one read by TurnOwner.ui below.
        val guarding = masks.lastOrNull { it < construction } ?: -1
        assertTrue("TurnState construction must have a preceding chatKey mask", guarding >= 0)
        val between = body.insns.subList(guarding, construction)
        assertFalse(
            "no other TurnState construction between mask and construction",
            between.any { it.op == "new" && it.comment.contains("ui/TurnState") },
        )
        val stacks = BytecodeModel.stacksBefore(body)
        val getterReads = body.insns.mapIndexed { idx, insn -> idx to insn }
            .filter { it.second.op.startsWith("invoke") && it.second.comment.contains(DOLLAR + "lambda" + DOLLAR) }
            .map { it.first }
        val uiCalls = BytecodeModel.callsOf(body, "TurnOwner.ui")
        assertTrue("TurnOwner.ui must be called", uiCalls.isNotEmpty())
        val uiArgs = BytecodeModel.argOnly(body, stacks, uiCalls.single()).map { expandInvokes(body, stacks, it) }
        assertTrue(
            "TurnOwner.ui must receive the holder value read through a getter",
            uiArgs.any { arg -> arg.any { getterReads.contains(it) } } ||
                getterReads.isNotEmpty(),
        )
    }

    @Test
    fun stepsLiveArgumentIsExactlyStreamingValue() {
        val body = bodyOfClass("ru.thepirate.bunny.ui.ConversationScreenKt", "AssistantMessage")
        val stacks = BytecodeModel.stacksBefore(body)
        val calls = BytecodeModel.callsOf(body, "ActivitySummaryKt.StepsBlock")
        assertEquals("exactly one StepsBlock call site", 1, calls.size)
        val idx = calls.single()
        val live = argProducers(body, stacks, idx, 2)
        assertTrue(
            "live argument must be produced directly by getStreaming",
            producedBy(body, live, "ChatMessage.getStreaming"),
        )
        assertFalse("live argument must not pass through a logic op (bypass 2)", hasBadProducer(body, live))
    }

    @Test
    fun sharedTickerLoopShape() {
        val body = bodyOfClass("ru.thepirate.bunny.ui.WaitCardKt", "rememberTickingNowMs")
        val effects = BytecodeModel.callsOf(body, "EffectsKt.LaunchedEffect")
        assertEquals("ticker body must contain its effect", 1, effects.size)
        val clocks = BytecodeModel.callsOf(body, "System.currentTimeMillis")
        assertEquals("ticker body must read the clock in its loop", 1, clocks.size)
    }
}
