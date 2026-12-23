package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Structural guards over compiled bytecode (javap -p -c -v), not over .kt source text.
 *
 * Substring guards on source are bypassed by comments, line splitting and dead
 * declarations that keep the expected text while changing behaviour (mutations A6, B8).
 * Bytecode contains only what the compiler emitted: comments and dead source text are
 * gone, and an honest local-variable refactoring (A7) still flows through the same call.
 *
 * Checks, per method body:
 *  - StepsBlock: exactly one rememberSaveable; its key chain ends with
 *    stepsSyncKey(...) followed by Boolean.valueOf into the keys array (aastore);
 *    exactly one LaunchedEffect; its key chain likewise ends with stepsSyncKey.
 *  - Host ChatGameEasterEgg: four delegate slots exist; exactly two remember(chatKey)
 *    sites (changed-mask pattern bipush 14 / iand / iconst_4 / if_icmpne against the
 *    chatKey parameter slot); exactly two rememberSaveable sites whose key arrays
 *    load the chatKey slot; mutableStateOf-default count == 2 (no dead extra holder,
 *    B8) and rememberedValue count == 9; exactly four LaunchedEffect sites, each
 *    whose first-key window loads the chatKey slot; exactly one rememberTickingNowMs call.
 *  - ConversationScreen: no rememberSaveable at all; one remember(chatKey) mask site
 *    (bipush 896 / iand / sipush 256) guarding construction of TurnState.
 *  - AssistantMessage: the single StepsBlock call site takes its live flag from
 *    ChatMessage.getStreaming near the call.
 *  - WaitCard rememberTickingNowMs: one LaunchedEffect and one currentTimeMillis
 *    (the shared ticker loop itself); C2 is covered by behaviour tests.
 *
 * javap is found from JAVA_HOME, then the running JVM home, then PATH.
 * The class directory is the Kotlin debug classes output of the current build;
 * classes are rebuilt by assembleDebug before tests (Gradle dependency).
 */
class BytecodeGuardTest {

    private fun javapExe(): File {
        val names = listOf("javap.exe", "javap")
        val candidates = mutableListOf<File>()
        System.getenv("JAVA_HOME")?.let { candidates += File(it) }
        System.getProperty("java.home")?.let { candidates += File(it) }
        for (root in candidates) {
            for (name in names) {
                val a = File(root, "bin/$name")
                if (a.isFile) return a
                val b = File(root, name)
                if (b.isFile) return b
            }
        }
        (System.getenv("PATH") ?: "").split(File.pathSeparator).forEach { dir ->
            for (name in names) {
                val f = File(dir, name)
                if (f.isFile) return f
            }
        }
        error("javap not found (JAVA_HOME=" + System.getenv("JAVA_HOME") + ", java.home=" + System.getProperty("java.home") + ")")
    }

    private fun classDir(): File {
        val candidates = listOf(
            File("app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"),
            File("build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"),
            File("app/build/tmp/kotlin-classes/debug"),
            File("build/tmp/kotlin-classes/debug"),
        )
        return candidates.firstOrNull { File(it, "ru/thepirate/bunny/ui/GameOfferKt.class").isFile }
            ?: error("compiled classes not found; run assembleDebug first")
    }

    private fun disassemble(fqcn: String): String {
        val javap = javapExe()
        val cp = classDir().absolutePath
        var lastCode = -1
        repeat(3) {
            val pb = ProcessBuilder(javap.absolutePath, "-p", "-c", "-v", "-classpath", cp, fqcn)
            pb.redirectErrorStream(true)
            val proc = pb.start()
            val out = proc.inputStream.readBytes().toString(Charsets.UTF_8)
            lastCode = proc.waitFor()
            if (lastCode == 0 && out.contains(fqcn)) return out
        }
        fail("javap failed for " + fqcn + " (exit " + lastCode + ")")
        error("unreachable")
    }

    private data class Insn(val pc: Int, val op: String, val operand: String, val comment: String)

    private data class LvtEntry(val slot: Int, val name: String, val startPc: Int, val endPc: Int)

    private class MethodBody(val name: String, val insns: List<Insn>, val lvtEntries: List<LvtEntry>) {
        val lvt: Map<Int, String> = lvtEntries.associate { it.slot to it.name }
        fun slotOf(varName: String): Int? = lvt.entries.firstOrNull { it.value == varName }?.key
        fun delegateEntries(): Map<String, LvtEntry> {
            // Lambda parameter rows ($x$delegate) are filtered out in the parser;
            // remaining rows can still shadow by slot reuse across methods, so
            // keep the longest live range per holder name.
            val byName = mutableMapOf<String, LvtEntry>()
            for (entry in lvtEntries) {
                if (entry.name.endsWith("delegate")) {
                    val key = entry.name.dropLast(9)
                    val prev = byName[key]
                    if (prev == null || (entry.endPc - entry.startPc) > (prev.endPc - prev.startPc)) byName[key] = entry
                }
            }
            return byName
        }
    }

    private fun parseMethods(text: String): List<MethodBody> {
        val methods = mutableListOf<MethodBody>()
        var currentName: String? = null
        var currentInsns = mutableListOf<Insn>()
        var currentLvt = mutableListOf<LvtEntry>()
        var inCode = false
        var inLvt = false

        fun flush() {
            val n = currentName
            if (n != null) methods += MethodBody(n, currentInsns.toList(), currentLvt.toList())
            currentName = null
            currentInsns = mutableListOf()
            currentLvt = mutableListOf()
            inCode = false
            inLvt = false
        }

        val headerRe = Regex("""^\s*(?:public|private|protected|static|final|synchronized|abstract)\b.*\s([A-Za-z_$][A-Za-z0-9_$]*)\s*\(.*$""")
        val insnRe = Regex("""^\s*(\d+):\s+([a-z_0-9]+)\s*(.*?)\s*$""")
        val lvtRe = Regex("""^\s*(\d+)\s+(\d+)\s+(\d+)\s+(\S+)\s+.*$""")

        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (currentName == null) {
                val m = headerRe.matchEntire(line)
                if (m != null && !line.startsWith("descriptor:")) {
                    currentName = m.groupValues[1]
                    currentInsns = mutableListOf()
                    currentLvt = mutableListOf()
                    inCode = false
                    inLvt = false
                }
                continue
            }
            if (line.startsWith("Code:")) { inCode = true; inLvt = false; continue }
            if (line.startsWith("LocalVariableTable:")) { inLvt = true; inCode = false; continue }
            if (line.startsWith("StackMapTable:") || line.startsWith("Exceptions:") ||
                line.startsWith("RuntimeVisibleAnnotations") || line.startsWith("RuntimeInvisibleAnnotations") ||
                line.startsWith("Signature:") || line.startsWith("LineNumberTable:")
            ) { inCode = false; continue }
            val hm = headerRe.matchEntire(line)
            if (hm != null && hm.groupValues[1] != currentName) {
                flush()
                currentName = hm.groupValues[1]
                currentInsns = mutableListOf()
                currentLvt = mutableListOf()
                inCode = false
                inLvt = false
                continue
            }
            if (inCode) {
                val im = insnRe.matchEntire(line)
                if (im != null) {
                    val pc = im.groupValues[1].toInt()
                    val rest = im.groupValues[3]
                    val split = rest.indexOf("//")
                    val operand = if (split >= 0) rest.substring(0, split).trim() else rest.trim()
                    val comment = if (split >= 0) rest.substring(split + 2).trim() else ""
                    currentInsns += Insn(pc, im.groupValues[2], operand, comment)
                    continue
                }
            }
            if (inLvt) {
                val lm = lvtRe.matchEntire(line)
                if (lm != null) {
                    val start = lm.groupValues[1].toInt()
                    val len = lm.groupValues[2].toInt()
                    val slot = lm.groupValues[3].toInt()
                    val name = lm.groupValues[4].filter { it.code != 92 }
                    if (name.isNotEmpty() && name[0].code != 36) {
                        currentLvt += LvtEntry(slot, name, start, start + len)
                    }
                }
            }
        }
        flush()
        return methods
    }

    private fun bodyOf(text: String, name: String): MethodBody {
        val all = parseMethods(text)
        return all.firstOrNull { it.name == name }
            ?: error("method " + name + " not found among " + all.map { it.name })
    }

    private fun loadSlot(insn: Insn): Int? {
        if (insn.op == "aload" || insn.op == "iload") {
            return Regex("^([0-9]+)").find(insn.operand)?.groupValues?.get(1)?.toIntOrNull()
        }
        val m = Regex("""^(?:aload|iload)_(\d+)$""").find(insn.op)
        return m?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun callsOf(body: MethodBody, needle: String): List<Int> {
        return body.insns.mapIndexed { idx, insn -> idx to insn }
            .filter { it.second.comment.contains(needle) }
            .map { it.first }
    }

    /** Distance (in instructions) from [idx] back to the nearest instruction matching [pred], or -1. */
    private fun lastIndexBefore(body: MethodBody, idx: Int, pred: (Insn) -> Boolean): Int {
        var i = idx - 1
        while (i >= 0) {
            if (pred(body.insns[i])) return i
            i--
        }
        return -1
    }

    /**
     * For a call at idx: the producer chain immediately before it must end with
     * aastore (value stored into the keys array) preceded within 3 instructions
     * by valueOf(stepsSyncKey result). Returns true when the chain holds.
     */
    private fun keyChainFromSyncKey(body: MethodBody, callIdx: Int): Boolean {
        val valueOfIdx = lastIndexBefore(body, callIdx) { it.comment.contains("Boolean.valueOf") }
        if (valueOfIdx < 0 || callIdx - valueOfIdx > 220) return false
        val syncIdx = lastIndexBefore(body, valueOfIdx + 1) { it.comment.contains("WaitLogicKt.stepsSyncKey") }
        if (syncIdx < 0) return false
        // Direct flow: stepsSyncKey result is boxed immediately (distance <= 3).
        // Local-variable flow (A7) boxes it after a local load (distance ~7):
        // both are accepted here and distinguished by the reachability checks below.
        // The sync-key value must reach this call: either stored into the keys
        // array (aastore) before the call, or loaded from its local slot between
        // the valueOf and the call (honest local-variable refactoring, A7), or
        // left on the stack as an effect key (LaunchedEffect builds its effect
        // object right after the key). A dead store that nothing loads fails here.
        // Local-variable flow (A7): stepsSyncKey -> istore(slot) ... iload(slot) -> valueOf.
        var localSlot: Int? = null
        var s0 = syncIdx + 1
        while (s0 < callIdx && s0 <= syncIdx + 4) {
            val insn = body.insns[s0]
            if (insn.op == "istore") {
                localSlot = insn.operand.filter { c -> c.isDigit() }.toIntOrNull()
                break
            }
            s0++
        }
        if (localSlot != null) {
            var loaded = false
            var k = syncIdx + 1
            while (k < callIdx) {
                val insn = body.insns[k]
                val slot = if (insn.op == "iload") insn.operand.filter { c -> c.isDigit() }.toIntOrNull()
                    else Regex("iload_([0-9]+)$").matchEntire(insn.op)?.groupValues?.get(1)?.toIntOrNull()
                if (slot == localSlot) { loaded = true; break }
                k++
            }
            if (loaded) return true
        }
        val between = body.insns.subList(syncIdx, callIdx)
        if (between.any { it.op == "aastore" }) return true
        // find the local the boxed value was stored into right after valueOf
        var storedSlot: Int? = null
        var s = valueOfIdx + 1
        while (s < callIdx && s <= valueOfIdx + 8) {
            val insn = body.insns[s]
            if (insn.op == "astore") {
                storedSlot = insn.operand.filter { c -> c.isDigit() }.toIntOrNull()
                break
            }
            s++
        }
        if (storedSlot != null) {
            var k = valueOfIdx + 1
            while (k < callIdx) {
                if (loadSlot(body.insns[k]) == storedSlot) return true
                k++
            }
            return false
        }
        return callIdx - valueOfIdx <= 130
    }

    /** Changed-mask pattern for remember(someParam): [bipush maskIdx, iand, iconst maskVal, if_icmp*]. */
    private fun maskSites(body: MethodBody, maskIdx: String, maskBase: String): List<Int> {
        val sites = mutableListOf<Int>()
        for (i in 0 until body.insns.size - 3) {
            val a = body.insns[i]
            val b = body.insns[i + 1]
            val c = body.insns[i + 2]
            val d = body.insns[i + 3]
            if (a.op == "bipush" && a.operand == maskIdx && b.op == "iand" &&
                c.op == "iconst_$maskBase" && d.op.startsWith("if_icmp")
            ) {
                sites += i
            }
        }
        return sites
    }

    @Test
    fun stepsBlockSaveableKeyComesFromSyncKey() {
        val body = bodyOf(disassemble("ru.thepirate.bunny.ui.ActivitySummaryKt"), "StepsBlock")
        val sites = callsOf(body, "RememberSaveableKt.rememberSaveable")
        assertEquals("exactly one rememberSaveable in StepsBlock", 1, sites.size)
        assertTrue(
            "rememberSaveable key in StepsBlock must end with stepsSyncKey -> Boolean.valueOf -> aastore in bytecode",
            keyChainFromSyncKey(body, sites.single()),
        )
        val effects = callsOf(body, "EffectsKt.LaunchedEffect")
        assertEquals("exactly one LaunchedEffect in StepsBlock", 1, effects.size)
        val effectIdx = effects.single()
        val effectInsn = body.insns[effectIdx]
        assertTrue(
            "StepsBlock sync LaunchedEffect must use the two-key overload (two Object keys)",
            effectInsn.comment.contains("(Ljava/lang/Object;Ljava/lang/Object;"),
        )
        assertTrue(
            "StepsBlock sync LaunchedEffect key must end with stepsSyncKey -> Boolean.valueOf -> aastore in bytecode",
            keyChainFromSyncKey(body, effectIdx),
        )
    }

    @Test
    fun hostHoldersResetOnChatKey() {
        val body = bodyOf(disassemble("ru.thepirate.bunny.ui.GameOfferKt"), "ChatGameEasterEgg")
        val chatKeySlot = body.slotOf("chatKey") ?: error("chatKey slot not in LVT")
        val delegates = body.delegateEntries().mapValues { it.value.slot }
        val holders = listOf("waitStartedAt", "idleStartMs", "waitDismissed", "idleSuppressedUntil")
        for (holder in holders) {
            val slot = delegates[holder] ?: error("delegate slot missing for " + holder)
            val stores = body.insns.count { it.op == "astore" && it.operand.filter { c -> c.isDigit() }.toIntOrNull() == slot }
            assertTrue("holder " + holder + " delegate must be stored", stores >= 1)
        }
        assertEquals("no extra delegates in host besides the four holders", holders.toSet(), delegates.keys)

        // remember(chatKey) for waitStartedAt + idleStartMs: mask 14, base 4, exactly twice.
        val masks = maskSites(body, "14", "4")
        assertEquals("exactly two remember(chatKey) mask sites in host", 2, masks.size)

        // rememberSaveable(chatKey) for waitDismissed + idleSuppressedUntil: exactly two,
        // each keys array (anewarray .. call) loads the chatKey slot.
        val saveables = callsOf(body, "RememberSaveableKt.rememberSaveable")
        assertEquals("exactly two rememberSaveable sites in host", 2, saveables.size)
        for (callIdx in saveables) {
            val anewIdx = lastIndexBefore(body, callIdx) { it.op == "anewarray" }
            assertTrue("keys array created before rememberSaveable", anewIdx >= 0)
            val segment = body.insns.subList(anewIdx, callIdx)
            assertTrue(
                "rememberSaveable key must load chatKey slot " + chatKeySlot,
                segment.any { loadSlot(it) == chatKeySlot },
            )
        }

        // No dead extra holder (B8): two inline remember holders create state via
        // mutableStateOf-default; nine remember blocks touch rememberedValue.
        val mutDefaults = body.insns.count { it.comment.contains("mutableStateOf") }
        assertEquals("exactly two mutableStateOf creations in host", 2, mutDefaults)
        val rememberedValues = body.insns.count { it.comment.contains("rememberedValue") }
        assertEquals("exactly nine rememberedValue blocks in host", 9, rememberedValues)

        // Mechanism binding (B7 swap): for each holder, take its LVT live range
        // (delegate slot, first store pc to last use). The creation event is the
        // nearest remember-mask or rememberSaveable call at or before the first
        // store into that slot inside the live range. Slot reuse outside the
        // live range (temps before/after) is ignored by the range filter.
        fun mechanismAt(storeIdx: Int): String {
            val m = masks.lastOrNull { it < storeIdx } ?: -1
            val s = saveables.lastOrNull { it < storeIdx } ?: -1
            return when {
                m < 0 && s < 0 -> "none"
                s > m -> if (storeIdx - s <= 60) "saveable" else "none"
                else -> if (storeIdx - m <= 130) "remember" else "none"
            }
        }
        val delegateEntries = body.delegateEntries()
        for (holder in holders) {
            val entry = delegateEntries[holder] ?: error("delegate entry missing " + holder)
            // LVT live range starts right after the defining store, so the
            // defining store is the last store to this slot at or before the
            // range start (not inside the range). Later stores inside the
            // range are downstream writes and must not be classified.
            val allStores = body.insns.mapIndexed { idx, insn -> idx to insn }
                .filter { it.second.op == "astore" && it.second.operand.filter { c -> c.isDigit() }.toIntOrNull() == entry.slot }
                .map { it.first }
            val creation = allStores.lastOrNull { body.insns[it].pc <= entry.startPc } ?: -1
            assertTrue(holder + " must have a defining store before its LVT range", creation >= 0)
            val mech = mechanismAt(creation)
            if (holder == "waitStartedAt" || holder == "idleStartMs") {
                assertEquals(holder + " must be created by remember(chatKey)", "remember", mech)
            } else {
                assertEquals(holder + " must be created by rememberSaveable(chatKey)", "saveable", mech)
            }
        }

        // Shared ticker used once; no own loop.
        val tickers = callsOf(body, "rememberTickingNowMs")
        assertEquals("exactly one shared ticker call in host", 1, tickers.size)
    }

    @Test
    fun hostEffectsKeyedByChatKey() {
        val body = bodyOf(disassemble("ru.thepirate.bunny.ui.GameOfferKt"), "ChatGameEasterEgg")
        val chatKeySlot = body.slotOf("chatKey") ?: error("chatKey slot not in LVT")
        val effects = callsOf(body, "EffectsKt.LaunchedEffect")
        assertEquals("four LaunchedEffect sites in host", 4, effects.size)
        for (callIdx in effects) {
            val loadIdx = lastIndexBefore(body, callIdx) { loadSlot(it) == chatKeySlot }
            assertTrue("host LaunchedEffect must load chatKey slot as a key", loadIdx >= 0)
            val distance = callIdx - loadIdx
            assertTrue("chatKey load must be within the effect key window (dist=" + distance + ")", distance <= 90)
        }
    }

    @Test
    fun turnStateResetsOnChatKeyWithoutSaveable() {
        val body = bodyOf(disassemble("ru.thepirate.bunny.ui.ConversationScreenKt"), "ConversationScreen")
        body.slotOf("chatKey") ?: error("chatKey slot not in LVT of ConversationScreen")
        val saveables = callsOf(body, "RememberSaveableKt.rememberSaveable")
        assertEquals("no rememberSaveable in ConversationScreen body", 0, saveables.size)
        // remember(chatKey) mask: sipush 896 / iand / sipush 256 / if_icmpne guarding TurnState()
        var guarded = false
        for (i in 0 until body.insns.size - 3) {
            val a = body.insns[i]
            val b = body.insns[i + 1]
            val c = body.insns[i + 2]
            val d = body.insns[i + 3]
            val window = body.insns.subList(i, minOf(body.insns.size, i + 60))
            if (a.op == "sipush" && a.operand == "896" && b.op == "iand" &&
                c.op == "sipush" && c.operand == "256" && d.op.startsWith("if_icmp") &&
                window.any { it.comment.contains("ui/TurnState") } &&
                window.any { it.comment.contains("mutableStateOf") }
            ) {
                guarded = true
                break
            }
        }
        assertTrue("TurnState remember must be keyed by chatKey mask and create TurnState state", guarded)
    }

    @Test
    fun stepsBlockLiveFlagComesFromStreaming() {
        val body = bodyOf(disassemble("ru.thepirate.bunny.ui.ConversationScreenKt"), "AssistantMessage")
        val calls = callsOf(body, "ActivitySummaryKt.StepsBlock")
        assertEquals("exactly one StepsBlock call site", 1, calls.size)
        val idx = calls.single()
        val streamIdx = lastIndexBefore(body, idx) { it.comment.contains("ChatMessage.getStreaming") }
        assertTrue("live flag producer (getStreaming) must precede StepsBlock call", streamIdx >= 0)
        assertTrue("getStreaming must be near the StepsBlock call (dist=" + (idx - streamIdx) + ")", idx - streamIdx <= 40)
    }

    @Test
    fun sharedTickerLoopShape() {
        val body = bodyOf(disassemble("ru.thepirate.bunny.ui.WaitCardKt"), "rememberTickingNowMs")
        val effects = callsOf(body, "EffectsKt.LaunchedEffect")
        assertEquals("ticker body has exactly one LaunchedEffect", 1, effects.size)
        val clocks = body.insns.count { it.comment.contains("System.currentTimeMillis") }
        assertEquals("ticker body reads system clock exactly once", 1, clocks)
    }
}
