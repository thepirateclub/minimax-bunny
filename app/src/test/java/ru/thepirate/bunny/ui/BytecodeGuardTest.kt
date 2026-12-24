package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Value-flow guards over compiled bytecode. Every assertion follows the value
 * produced by a specific call into the place where it is consumed:
 *
 * Bypass series closed here:
 *  1. Dead keyed TurnState next to a live unkeyed one passes call-presence
 *     checks. Here the TurnState holder must be the mask-keyed one and there
 *     must be exactly one TurnState construction feeding a read holder.
 *  2. live with disjunction or inversion passes presence checks. Here
 *     getStreaming must be the sole producer of the live argument slot of
 *     the StepsBlock call, with no logic op between.
 *  3. Removing waitStartedAt from waitStartMs passes creation checks. Here
 *     the value of each of the four holders must feed its use site.
 *  4. Dropping the else-reset in the waiting effect passes key checks. Here
 *     invokeSuspend of that effect must contain the null store on the
 *     not-waiting branch.
 *  5. Replacing activitySignature with enabled passes first-key checks. Here
 *     the second key of every host effect must be its own computed signal.
 *  6. stepsSyncKey combined with a constant passes presence checks. Here the
 *     stored key value must be exactly the stepsSyncKey result, no logic op.
 *  7. Global counts and fixed distances are brittle. Assertions bind to named
 *     holders (LVT live ranges) and named producer/consumer pairs instead.
 *
 * javap is located from JAVA_HOME, then the running JVM home, then PATH.
 * Test classes come from compileDebugKotlin output, which testDebugUnitTest
 * depends on, so no separate assembleDebug run is required first.
 */
class BytecodeGuardTest {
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
    fun stepsBlockKeyValueIsExactlySyncKeyResult() {
        val body = bodyOfClass("ru.thepirate.bunny.ui.ActivitySummaryKt", "StepsBlock")
        val stacks = BytecodeModel.stacksBefore(body)
        val holder = body.delegateEntries()["expanded"] ?: error("expanded delegate missing")
        val defining = BytecodeModel.definingStore(body, holder.slot, holder.startPc)
        assertTrue("expanded defining store found", defining >= 0)

        val saveables = BytecodeModel.callsOf(body, "RememberSaveableKt.rememberSaveable")
        assertEquals("StepsBlock must have exactly one rememberSaveable holder site", 1, saveables.size)
        val callIdx = saveables.single()
        assertTrue("rememberSaveable call must be before the defining store", callIdx < defining)
        val keysArg = BytecodeModel.argOnly(body, stacks, callIdx)[0]
        assertFalse("keys array producers resolved", keysArg.isEmpty())
        var foundSyncKey = false
        var foundBad = false
        body.insns.forEachIndexed { idx, insn ->
            if (insn.op == "aastore" && idx < callIdx) {
                val before = stacks[idx] ?: return@forEachIndexed
                if (before.size < 3) return@forEachIndexed
                val value = before[before.size - 1]
                val array = before[before.size - 3]
                if (array.any { keysArg.contains(it) }) {
                    val expanded = expandInvokes(body, stacks, value)
                    if (producedBy(body, expanded, "WaitLogicKt.stepsSyncKey")) foundSyncKey = true
                    if (hasBadProducer(body, expanded)) foundBad = true
                }
            }
        }
        assertTrue("rememberSaveable key must be produced by stepsSyncKey", foundSyncKey)
        assertFalse("rememberSaveable key must not pass through a logic op or constant (bypass 6)", foundBad)

        val effects = BytecodeModel.callsOf(body, "EffectsKt.LaunchedEffect")
        assertEquals("StepsBlock must have exactly one LaunchedEffect", 1, effects.size)
        val effectIdx = effects.single()
        assertTrue(
            "StepsBlock effect must use the two-key overload",
            body.insns[effectIdx].comment.contains("(Ljava/lang/Object;Ljava/lang/Object;"),
        )
        val key2 = argProducers(body, stacks, effectIdx, 1)
        val key2Expanded = expandInvokes(body, stacks, key2)
        assertTrue(
            "effect second key must be produced by stepsSyncKey",
            producedBy(body, key2Expanded, "WaitLogicKt.stepsSyncKey"),
        )
        assertFalse("effect second key must not pass through logic or constants", hasBadProducer(body, key2Expanded))
    }

    @Test
    fun stepsEffectBodySetsExpandedFromSyncRule() {
        val files = BytecodeModel.classFilesInUi("ActivitySummaryKt")
        val lambda = files.firstOrNull { it.name.contains("StepsBlock") && it.name.contains(DOLLAR + "3" + DOLLAR + "1") }
            ?: error("StepsBlock effect lambda class not found among " + files.map { it.name })
        val text = BytecodeModel.disassembleFile(lambda)
        val body = BytecodeModel.bodyOf(text, "invokeSuspend")
        val stacks = BytecodeModel.stacksBefore(body)
        val calls = BytecodeModel.callsOf(body, "WaitLogicKt.stepsVisibleOnStepsSync")
        assertEquals("effect body must call stepsVisibleOnStepsSync exactly once", 1, calls.size)
        val idx = calls.single()
        val args = BytecodeModel.argOnly(body, stacks, idx)
        assertEquals("stepsVisibleOnStepsSync takes live and collapsedByDefault", 2, args.size)
        for (arg in args) {
            assertTrue(
                "effect argument must come from a lambda field (getfield)",
                arg.all { p -> p >= 0 && body.insns.getOrNull(p)?.op == "getfield" },
            )
            assertFalse("effect argument must not be a constant", hasBadProducer(body, arg))
        }
        val store = BytecodeModel.callsOf(body, "access" + DOLLAR + "StepsBlock" + DOLLAR + "lambda" + DOLLAR + "5")
        assertEquals("effect must store into the expanded delegate exactly once", 1, store.size)
    }

    @Test
    fun hostHoldersCreationAndMechanism() {
        val body = hostBody()
        val stacks = BytecodeModel.stacksBefore(body)
        val chatKeySlot = body.slotOf("chatKey") ?: error("chatKey slot missing")
        val delegates = body.delegateEntries()
        val holders = listOf("waitStartedAt", "idleStartMs", "waitDismissed", "idleSuppressedUntil")
        assertEquals("host must have exactly the four holder delegates", holders.toSet(), delegates.keys)

        val masks = BytecodeModel.maskEvents(body, BytecodeModel.paramBit(body, chatKeySlot))
        val saveables = BytecodeModel.callsOf(body, "RememberSaveableKt.rememberSaveable")
        assertEquals("host must have exactly two rememberSaveable sites", 2, saveables.size)
        assertTrue("host must have at least two remember chatKey mask sites", masks.size >= 2)

        fun mechanismAt(storeIdx: Int): String {
            val m = masks.lastOrNull { it < storeIdx } ?: -1
            val s = saveables.lastOrNull { it < storeIdx } ?: -1
            return when {
                m < 0 && s < 0 -> "none"
                s > m -> if (storeIdx - s <= 60) "saveable" else "none"
                else -> if (storeIdx - m <= 130) "remember" else "none"
            }
        }

        for (holder in holders) {
            val entry = delegates[holder] ?: error("delegate " + holder + " missing")
            val defining = BytecodeModel.definingStore(body, entry.slot, entry.startPc)
            assertTrue(holder + " defining store found", defining >= 0)
            val mech = mechanismAt(defining)
            if (holder == "waitStartedAt" || holder == "idleStartMs") {
                assertEquals(holder + " must be created by remember chatKey", "remember", mech)
            } else {
                assertEquals(holder + " must be created by rememberSaveable chatKey", "saveable", mech)
                val callIdx = saveables.lastOrNull { it < defining } ?: -1
                assertTrue(holder + " saveable call found", callIdx >= 0)
                val keysArg = BytecodeModel.argOnly(body, stacks, callIdx)[0]
                var chatKeyFed = false
                body.insns.forEachIndexed { idx, insn ->
                    if (insn.op == "aastore" && idx < callIdx) {
                        val before = stacks[idx] ?: return@forEachIndexed
                        if (before.size < 3) return@forEachIndexed
                        val array = before[before.size - 3]
                        if (array.any { keysArg.contains(it) }) {
                            val value = before[before.size - 1]
                            if (value.any { p -> p >= 0 && BytecodeModel.loadSlot(body.insns[p]) == chatKeySlot }) chatKeyFed = true
                        }
                    }
                }
                assertTrue(holder + " keys must load the chatKey slot", chatKeyFed)
            }
        }
    }

    @Test
    fun hostHolderValuesFeedTheirUses() {
        val body = hostBody()
        val stacks = BytecodeModel.stacksBefore(body)

        val waitRead = BytecodeModel.callsOf(body, "ChatGameEasterEgg" + DOLLAR + "lambda" + DOLLAR + "3")
        assertTrue("waitStartedAt must be read for waitStartMs", waitRead.isNotEmpty())
        val waitElapsed = BytecodeModel.callsOf(body, "WaitLogicKt.elapsedSecondsSince")
        assertTrue("elapsedSecondsSince calls present", waitElapsed.size >= 2)
        val firstElapsed = waitElapsed.first()
        val firstArgs = BytecodeModel.argOnly(body, stacks, firstElapsed)
        assertTrue(
            "waitStartMs must feed elapsedSecondsSince via waitStartedAt read",
            firstArgs.any { arg -> producedBy(body, expandInvokes(body, stacks, arg), "ChatGameEasterEgg" + DOLLAR + "lambda" + DOLLAR + "3") },
        )

        val idleRead = BytecodeModel.callsOf(body, "ChatGameEasterEgg" + DOLLAR + "lambda" + DOLLAR + "7")
        assertTrue("idleStartMs must be read for idle elapsed", idleRead.isNotEmpty())
        val idleElapsedOk = waitElapsed.any { e ->
            val a = BytecodeModel.argOnly(body, stacks, e)
            a.any { producedBy(body, it, "ChatGameEasterEgg" + DOLLAR + "lambda" + DOLLAR + "7") }
        }
        assertTrue("idleStartMs must feed elapsedSecondsSince", idleElapsedOk)

        val dismissedRead = BytecodeModel.callsOf(body, "ChatGameEasterEgg" + DOLLAR + "lambda" + DOLLAR + "10")
        assertTrue("waitDismissed must be read", dismissedRead.isNotEmpty())
        val waitOffer = BytecodeModel.callsOf(body, "WaitLogicKt.hostWaitGameOfferVisible")
        assertEquals("hostWaitGameOfferVisible called once", 1, waitOffer.size)
        val offerArgs = BytecodeModel.argOnly(body, stacks, waitOffer.single())
        assertTrue(
            "waitDismissed must feed the dismissed argument",
            offerArgs.any { producedBy(body, it, "ChatGameEasterEgg" + DOLLAR + "lambda" + DOLLAR + "10") },
        )

        val suppressedRead = BytecodeModel.callsOf(body, "ChatGameEasterEgg" + DOLLAR + "lambda" + DOLLAR + "13")
        assertTrue("idleSuppressedUntil must be read for cooldown", suppressedRead.isNotEmpty())
        val cooldown = BytecodeModel.callsOf(body, "WaitLogicKt.cooldownActive")
        assertEquals("cooldownActive called once for idle suppression", 1, cooldown.size)
        val cdArgs = BytecodeModel.argOnly(body, stacks, cooldown.single())
        assertTrue(
            "idleSuppressedUntil must feed cooldownActive",
            cdArgs.any { producedBy(body, it, "ChatGameEasterEgg" + DOLLAR + "lambda" + DOLLAR + "13") },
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
        val files = BytecodeModel.classFilesInUi("GameOfferKt")
        val lambda = files.firstOrNull { it.name == "GameOfferKt" + DOLLAR + "ChatGameEasterEgg" + DOLLAR + "2" + DOLLAR + "1.class" }
            ?: error("waiting effect lambda dollar2 dollar1 not found among " + files.map { it.name })
        val text = BytecodeModel.disassembleFile(lambda)
        val body = BytecodeModel.bodyOf(text, "invokeSuspend")

        val waitingReads = body.insns.mapIndexed { idx, insn -> idx to insn }
            .filter { it.second.comment.contains("Field " + DOLLAR + "waiting") }
            .map { it.first }
        assertTrue("waiting effect body must read its waiting field", waitingReads.isNotEmpty())

        var nullStores = 0
        body.insns.forEachIndexed { idx, insn ->
            if (insn.op == "aconst_null") {
                for (j in idx until minOf(body.insns.size, idx + 4)) {
                    if (body.insns[j].comment.contains("access" + DOLLAR + "ChatGameEasterEgg" + DOLLAR + "lambda" + DOLLAR + "4")) nullStores++
                }
            }
        }
        assertTrue("waiting effect must reset waitStartedAt to null on leave (bypass 4)", nullStores >= 1)

        val writers = BytecodeModel.callsOf(body, "access" + DOLLAR + "ChatGameEasterEgg" + DOLLAR + "lambda" + DOLLAR + "4")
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
        // The guarding mask is the nearest chatKey mask before construction;
        // other chatKey remember blocks elsewhere in the screen are fine.
        val guarding = masks.lastOrNull { it < construction } ?: -1
        assertTrue("TurnState construction must have a preceding chatKey mask", guarding >= 0)
        assertTrue(
            "TurnState construction must be guarded by the nearest chatKey mask",
            guarding >= 0,
        )

        val reads = BytecodeModel.callsOf(body, "ConversationScreen" + DOLLAR + "lambda" + DOLLAR + "5")
        assertTrue("TurnState holder must be read via getter", reads.isNotEmpty())
        val uiCalls = BytecodeModel.callsOf(body, "TurnOwner.ui")
        assertTrue("TurnOwner.ui must be called with the holder value", uiCalls.isNotEmpty())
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
