package ru.thepirate.bunny.ui

import org.junit.Assert.fail
import java.io.File

/**
 * Shared bytecode model for structural guards: javap location, disassembly,
 * javap parsing (instructions + LVT ranges) and a small abstract interpreter
 * that tracks, for every instruction, the producer instructions feeding the
 * operand stack and the locals. Guards use it to follow values (which call
 * produced the value consumed here), not mere call presence.
 *
 * javap is found from JAVA_HOME, then the running JVM home, then PATH.
 * Classes come from the Kotlin debug classes output; testDebugUnitTest
 * depends on compileDebugKotlin, so they are rebuilt from current sources.
 */
internal object BytecodeModel {

    private fun javapExe(): File {
        val names = listOf("javap.exe", "javap")
        val candidates = mutableListOf<File>()
        System.getenv("JAVA_HOME")?.let { candidates += File(it) }
        System.getProperty("java.home")?.let { candidates += File(it) }
        for (root in candidates) {
            for (name in names) {
                val a = File(root, "bin/" + name)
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

    internal fun classDir(): File {
        val candidates = listOf(
            File("app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"),
            File("build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"),
            File("app/build/tmp/kotlin-classes/debug"),
            File("build/tmp/kotlin-classes/debug"),
        )
        return candidates.firstOrNull { File(it, "ru/thepirate/bunny/ui/GameOfferKt.class").isFile }
            ?: error("compiled classes not found; testDebugUnitTest should have run compileDebugKotlin first")
    }

    internal fun disassemble(fqcn: String): String {
        return runJavap(listOf("-p", "-c", "-v", "-classpath", classDir().absolutePath, fqcn), fqcn)
    }

    internal fun disassembleFile(file: File): String {
        return runJavap(listOf("-p", "-c", "-v", "-classpath", classDir().absolutePath, file.absolutePath), file.name)
    }

    private fun runJavap(args: List<String>, marker: String): String {
        val javap = javapExe()
        var lastCode = -1
        repeat(3) {
            val pb = ProcessBuilder(listOf(javap.absolutePath) + args)
            pb.redirectErrorStream(true)
            val proc = pb.start()
            val out = proc.inputStream.readBytes().toString(Charsets.UTF_8)
            lastCode = proc.waitFor()
            if (lastCode == 0 && out.contains(marker)) return out
        }
        fail("javap failed for " + marker + " (exit " + lastCode + ")")
        error("unreachable")
    }

    internal fun classFilesInUi(prefix: String): List<File> {
        val dir = File(classDir(), "ru/thepirate/bunny/ui")
        return dir.listFiles()?.filter { it.name.startsWith(prefix) }?.sortedBy { it.name } ?: emptyList()
    }

    internal data class Insn(val pc: Int, val op: String, val operand: String, val comment: String)

    internal data class LvtEntry(val slot: Int, val name: String, val startPc: Int, val endPc: Int)

    internal class MethodBody(val name: String, val insns: List<Insn>, val lvtEntries: List<LvtEntry>) {
        val lvt: Map<Int, String> = lvtEntries.associate { it.slot to it.name }
        fun slotOf(varName: String): Int? = lvtEntries.firstOrNull { it.name == varName }?.slot
        fun entryOf(varName: String): LvtEntry? {
            var best: LvtEntry? = null
            for (entry in lvtEntries) {
                if (entry.name == varName) {
                    val prev = best
                    if (prev == null || (entry.endPc - entry.startPc) > (prev.endPc - prev.startPc)) best = entry
                }
            }
            return best
        }
        fun entryOfSlot(slot: Int, pc: Int): LvtEntry? {
            var best: LvtEntry? = null
            for (entry in lvtEntries) {
                if (entry.slot == slot && pc in entry.startPc until entry.endPc) {
                    val prev = best
                    if (prev == null || (entry.endPc - entry.startPc) > (prev.endPc - prev.startPc)) best = entry
                }
            }
            return best
        }
        fun delegateEntries(): Map<String, LvtEntry> {
            val out = mutableMapOf<String, LvtEntry>()
            for (entry in lvtEntries) {
                if (entry.name.endsWith("delegate")) {
                    val key = entry.name.dropLast(9)
                    val prev = out[key]
                    if (prev == null || (entry.endPc - entry.startPc) > (prev.endPc - prev.startPc)) out[key] = entry
                }
            }
            return out
        }
    }

    internal fun parseMethods(text: String): List<MethodBody> {
        val methods = mutableListOf<MethodBody>()
        var currentName: String? = null
        var currentInsns = mutableListOf<Insn>()
        var currentLvt = mutableListOf<LvtEntry>()
        var inCode = false
        var inLvt = false
        var switchIdx = -1

        fun flush() {
            val n = currentName
            if (n != null) methods += MethodBody(n, currentInsns.toList(), currentLvt.toList())
            currentName = null
            currentInsns = mutableListOf()
            currentLvt = mutableListOf()
            inCode = false
            inLvt = false
            switchIdx = -1
        }

        val headerRe = Regex("""^\s*(?:public|private|protected|static|final|synchronized|abstract)\b.*\s([A-Za-z_$][A-Za-z0-9_$]*)\s*\(.*$""")
        val insnRe = Regex("""^\s*(\d+):\s+([a-z_0-9]+)\s*(.*?)\s*$""")
        val lvtRe = Regex("""^\s*(\d+)\s+(\d+)\s+(\d+)\s+(\S+)\s+.*$""")
        val caseRe = Regex("""^(?:\d+|default):\s+(\d+)\s*$""")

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
                    switchIdx = -1
                }
                continue
            }
            if (line.startsWith("descriptor:") || line.startsWith("flags:") || line.startsWith("stack=")) { continue }
            if (line.startsWith("Code:")) { inCode = true; inLvt = false; switchIdx = -1; continue }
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
                switchIdx = -1
                continue
            }
            if (inCode && switchIdx >= 0) {
                val cm = caseRe.matchEntire(line)
                if (cm != null) {
                    val target = cm.groupValues[1]
                    val prev = currentInsns[switchIdx]
                    currentInsns[switchIdx] = prev.copy(operand = (prev.operand + " " + target).trim())
                    continue
                }
                // Case line may carry several targets after the colon.
                val multi = line.removePrefix("default:").trim()
                val nums = multi.split(Regex("[ 	]+")).mapNotNull { it.toIntOrNull() }
                if (nums.isNotEmpty() && line.contains(':')) {
                    val prev = currentInsns[switchIdx]
                    currentInsns[switchIdx] = prev.copy(operand = (prev.operand + " " + nums.joinToString(" ")).trim())
                    continue
                }
                // Stay in switch mode until the closing brace line: javap
                // prints an empty line, then case lines, then "}".
                if (line != "}") continue
                switchIdx = -1
            }
            if (inCode && switchIdx >= 0) {
                // Switch data lines that failed caseRe: skip them so they are
                // not parsed as instructions (javap prints targets on own lines).
                continue
            }
            if (inCode) {
                val im = insnRe.matchEntire(line)
                if (im != null) {
                    val pc = im.groupValues[1].toInt()
                    val rest = im.groupValues[3]
                    val split = rest.indexOf("//")
                    var opName = im.groupValues[2]
                    var operand = if (split >= 0) rest.substring(0, split).trim() else rest.trim()
                    if (opName == "tableswitch" || opName == "lookupswitch") {
                        // Keep the whole switch header (default + case targets are
                        // on following lines; successors() needs the targets).
                        operand = (operand + " " + rest.substring(split.coerceAtLeast(0))).trim()
                    }
                    val comment = if (split >= 0) rest.substring(split + 2).trim() else ""
                    currentInsns += Insn(pc, opName, operand, comment)
                    if (opName == "tableswitch" || opName == "lookupswitch") switchIdx = currentInsns.size - 1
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

    internal fun bodyOf(text: String, name: String): MethodBody {
        val all = parseMethods(text)
        return all.firstOrNull { it.name == name }
            ?: error("method " + name + " not found among " + all.map { it.name })
    }

    internal fun callsOf(body: MethodBody, needle: String): List<Int> {
        return body.insns.mapIndexed { idx, insn -> idx to insn }
            .filter { it.second.comment.contains(needle) }
            .map { it.first }
    }

    internal fun loadSlot(insn: Insn): Int? {
        if (insn.op == "aload" || insn.op == "iload" || insn.op == "lload" || insn.op == "fload" || insn.op == "dload") {
            return Regex("^([0-9]+)").find(insn.operand)?.groupValues?.get(1)?.toIntOrNull()
        }
        val m = Regex("""^(?:aload|iload|lload|fload|dload)_([0-9]+)$""").find(insn.op)
        return m?.groupValues?.get(1)?.toIntOrNull()
    }

    internal fun storeSlotOf(insn: Insn): Int? {
        if (insn.op == "astore" || insn.op == "istore" || insn.op == "lstore" || insn.op == "fstore" || insn.op == "dstore") {
            return insn.operand.filter { c -> c.isDigit() }.toIntOrNull()
        }
        val m = Regex("""^(?:astore|istore|lstore|fstore|dstore)_([0-9]+)$""").find(insn.op)
        return m?.groupValues?.get(1)?.toIntOrNull()
    }

    internal fun isLogicOp(insn: Insn): Boolean =
        insn.op == "ior" || insn.op == "iand" || insn.op == "ixor" || insn.op == "ineg"

    internal fun isConstPush(insn: Insn): Boolean =
        insn.op.startsWith("iconst") || insn.op == "bipush" || insn.op == "sipush" ||
            insn.op == "ldc" || insn.op == "ldc_w" || insn.op == "ldc2_w" || insn.op == "aconst_null"

    /** Type tokens in the argument list starting at the first '(' of a descriptor/comment. */
    internal fun argCount(comment: String): Int {
        var i = comment.indexOf('(')
        if (i < 0) return 0
        i++
        var count = 0
        while (i < comment.length) {
            val c = comment[i]
            when {
                c == ')' -> return count
                c == 'L' -> {
                    count++
                    val semi = comment.indexOf(';', i)
                    if (semi < 0) return count
                    i = semi + 1
                }
                c == '[' -> {
                    count++
                    i++
                    while (i < comment.length && comment[i] == '[') i++
                    if (i < comment.length && comment[i] == 'L') {
                        val semi = comment.indexOf(';', i)
                        i = if (semi < 0) comment.length else semi + 1
                    } else {
                        i++
                    }
                }
                c == '(' -> {
                    count++
                    var depth = 0
                    while (i < comment.length) {
                        if (comment[i] == '(') depth++
                        else if (comment[i] == ')') {
                            depth--
                            if (depth == 0) { i++; break }
                        }
                        i++
                    }
                }
                c == 'Z' || c == 'B' || c == 'C' || c == 'D' || c == 'F' || c == 'I' || c == 'J' || c == 'S' -> {
                    count++
                    i++
                }
                else -> i++
            }
        }
        return count
    }

    internal fun returnsVoid(comment: String): Boolean {
        var i = comment.indexOf('(')
        if (i < 0) return true
        var depth = 0
        while (i < comment.length) {
            val c = comment[i]
            if (c == '(') depth++
            else if (c == ')') {
                depth--
                if (depth == 0) return comment.getOrNull(i + 1) == 'V'
            }
            i++
        }
        return true
    }
    internal fun stacksBefore(body: MethodBody) = BytecodeFlow.stacksBefore(body)
    internal fun argStacks(body: MethodBody, stacks: List<List<Set<Int>>?>, callIdx: Int) = BytecodeFlow.argStacks(body, stacks, callIdx)
    internal fun argOnly(body: MethodBody, stacks: List<List<Set<Int>>?>, callIdx: Int) = BytecodeFlow.argOnly(body, stacks, callIdx)
    internal fun definingStore(body: MethodBody, slot: Int, limitPc: Int) = BytecodeFlow.definingStore(body, slot, limitPc)
    internal fun paramBit(body: MethodBody, slot: Int) = BytecodeFlow.paramBit(body, slot)
    internal fun maskEvents(body: MethodBody, bit: String) = BytecodeFlow.maskEvents(body, bit)
}
