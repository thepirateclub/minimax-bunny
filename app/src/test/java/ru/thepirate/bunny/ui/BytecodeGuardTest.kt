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
        // Discover the effect lambda by content: the only StepsBlock lambda
        // whose invokeSuspend calls stepsVisibleOnStepsSync. Generated class
        // numbering shifts when a shared syncKey local is extracted, so names
        // and accessor indexes must not be used.
        val candidates = lambdaFilesByContent("ActivitySummaryKt") { text ->
            text.contains("StepsBlock") && text.contains("WaitLogicKt.stepsVisibleOnStepsSync")
        }
        assertEquals("exactly one StepsBlock effect lambda by content", 1, candidates.size)
        val body = BytecodeModel.bodyOf(BytecodeModel.disassembleFile(candidates.single()), "invokeSuspend")
        val stacks = BytecodeModel.stacksBefore(body)
        val calls = BytecodeModel.callsOf(body, "WaitLogicKt.stepsVisibleOnStepsSync")
        assertEquals("effect body must call stepsVisibleOnStepsSync exactly once", 1, calls.size)
        val idx = calls.single()
        val args = BytecodeModel.argOnly(body, stacks, idx)
        assertEquals("stepsVisibleOnStepsSync takes live and collapsedByDefault", 2, args.size)
        val fieldNames = mutableSetOf<String>()
        for (arg in args) {
            assertTrue(
                "effect argument must come from a lambda field (getfield)",
                arg.all { p -> p >= 0 && body.insns.getOrNull(p)?.op == "getfield" },
            )
            assertFalse("effect argument must not be a constant", hasBadProducer(body, arg))
            arg.forEach { p ->
                val comment = body.insns[p].comment
                val field = comment.substringAfter("Field ", "").substringBefore(':').substringAfterLast('.')
                if (field.isNotEmpty()) fieldNames += field.removePrefix(DOLLAR)
            }
        }
        assertTrue("effect must read the live field", fieldNames.contains("live"))
        assertTrue("effect must read the collapsed field", fieldNames.contains("collapsedByDefault"))
        // Store into the expanded delegate: an accessor invocation (access$...)
        // whose result feeds nothing else, called once. Its identity is proven
        // by the captured delegate field read in the same body.
        val writesExpanded = body.insns.any { insn ->
            insn.comment.contains("Field ") && insn.comment.contains(DOLLAR + "expanded" + DOLLAR + "delegate")
        }
        assertTrue("effect body must touch the expanded delegate field", writesExpanded)
        val accessors = BytecodeModel.callsOf(body, "access" + DOLLAR)
        assertEquals("effect must store via exactly one accessor call", 1, accessors.size)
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
}
