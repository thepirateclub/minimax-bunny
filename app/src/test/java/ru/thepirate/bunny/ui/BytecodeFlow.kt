package ru.thepirate.bunny.ui

/**
 * Operand-stack abstract interpretation for BytecodeModel: tracks, for every
 * instruction, the producer instructions feeding the operand stack and the
 * locals. Split out of BytecodeModel.kt to keep both files under 500 lines;
 * internal visibility keeps the single-module API unchanged.
 */
internal object BytecodeFlow {

    // ---------- abstract interpretation over the operand stack ----------

    private fun isWideProducer(body: BytecodeModel.MethodBody, producerIdx: Int): Boolean {
        if (producerIdx < 0) return false
        val op = body.insns.getOrNull(producerIdx)?.op ?: return false
        return op.startsWith("lload") || op == "ldc2_w" || op.startsWith("lconst") || op.startsWith("dconst") || op.startsWith("dload")
    }

    private fun transfer(
        body: BytecodeModel.MethodBody, idx: Int,
        stackIn: List<Set<Int>>, localsIn: Map<Int, Set<Int>>,
    ): Pair<List<Set<Int>>, Map<Int, Set<Int>>>? {
        val insn = body.insns[idx]
        var op = insn.op
        if (op.endsWith("_w")) op = op.dropLast(2)
        val stack = stackIn.toMutableList()
        val locals = localsIn.toMutableMap()

        fun pop(): Set<Int>? = if (stack.isEmpty()) null else stack.removeAt(stack.size - 1)
        fun push(v: Set<Int>) { stack.add(v) }
        fun pops(n: Int): Boolean {
            if (stack.size < n) return false
            repeat(n) { pop() }
            return true
        }

        val loadOps = setOf("aload", "iload", "lload", "fload", "dload")
        val storeOps = setOf("astore", "istore", "lstore", "fstore", "dstore")
        val isLoad = loadOps.contains(op) || Regex("""^(?:aload|iload|lload|fload|dload)_[0-9]+$""").matches(op)
        val isStore = storeOps.contains(op) || Regex("""^(?:astore|istore|lstore|fstore|dstore)_[0-9]+$""").matches(op)
        when {
            isLoad -> {
                val slot = BytecodeModel.loadSlot(insn) ?: return null
                // Keep the load instruction itself in the producer set so guards
                // can tell which slot was loaded (parameter seeds are shared).
                push((locals[slot] ?: setOf(idx)) union setOf(idx))
            }
            isStore -> {
                val slot = BytecodeModel.storeSlotOf(insn) ?: return null
                val v = pop() ?: return null
                locals[slot] = v
            }
            op == "iinc" -> {
                val slot = Regex("^([0-9]+)").find(insn.operand)?.groupValues?.get(1)?.toIntOrNull() ?: return null
                locals[slot] = setOf(idx)
            }
            op.startsWith("iconst") || op == "bipush" || op == "sipush" || op.startsWith("ldc") ||
                op == "aconst_null" || op.startsWith("lconst") || op.startsWith("fconst") || op.startsWith("dconst") -> {
                push(setOf(idx))
            }
            op.startsWith("invoke") -> {
                val argc = BytecodeModel.argCount(insn.comment)
                val pops = argc + if (op == "invokestatic" || op == "invokedynamic") 0 else 1
                if (!pops(pops)) return null
                if (!BytecodeModel.returnsVoid(insn.comment)) push(setOf(idx))
            }
            op == "getfield" -> { if (pop() == null) return null; push(setOf(idx)) }
            op == "putfield" -> { if (!pops(2)) return null }
            op == "getstatic" -> push(setOf(idx))
            op == "putstatic" -> { if (pop() == null) return null }
            op == "new" -> push(setOf(idx))
            op == "newarray" || op == "anewarray" -> { if (pop() == null) return null; push(setOf(idx)) }
            op == "multianewarray" -> {
                val dims = Regex("^([0-9]+)").find(insn.operand)?.groupValues?.get(1)?.toIntOrNull() ?: return null
                if (!pops(dims)) return null
                push(setOf(idx))
            }
            op == "dup" -> { push(stack.lastOrNull() ?: setOf(idx)) }
            op == "dup_x1" -> {
                if (stack.size < 2) return null
                val top = stack[stack.size - 1]
                stack.add(stack.size - 1, top)
            }
            op == "dup_x2" -> { push(stack.lastOrNull() ?: setOf(idx)) }
            op == "dup2" -> {
                val top = stack.lastOrNull() ?: return null
                push(top)
                if (!isWideProducer(body, top.singleOrNull() ?: -1)) push(top)
            }
            op == "swap" -> {
                if (stack.size < 2) return null
                val a = stack.removeAt(stack.size - 1)
                val b = stack.removeAt(stack.size - 1)
                push(a); push(b)
            }
            op == "pop" -> { if (pop() == null) return null }
            op == "pop2" -> {
                val top = stack.lastOrNull() ?: return null
                pop()
                if (!top.all { isWideProducer(body, it) }) { if (pop() == null) return null }
            }
            op == "arraylength" -> { if (pop() == null) return null; push(setOf(idx)) }
            op == "iaload" || op == "laload" || op == "faload" || op == "daload" || op == "aaload" ||
                op == "baload" || op == "caload" || op == "saload" -> {
                if (!pops(2)) return null; push(setOf(idx))
            }
            op == "iastore" || op == "lastore" || op == "fastore" || op == "dastore" || op == "aastore" ||
                op == "bastore" || op == "castore" || op == "sastore" -> {
                if (!pops(3)) return null
            }
            op == "checkcast" -> { /* value unchanged */ }
            op == "instanceof" -> { if (pop() == null) return null; push(setOf(idx)) }
            op.startsWith("if") -> {
                val n = if (op.startsWith("if_icmp") || op.startsWith("if_acmp")) 2 else 1
                if (!pops(n)) return null
            }
            op == "goto" || op == "jsr" || op == "return" || op == "nop" -> { /* unchanged */ }
            op == "tableswitch" || op == "lookupswitch" -> { if (pop() == null) return null }
            op == "ireturn" || op == "lreturn" || op == "freturn" || op == "dreturn" || op == "areturn" ||
                op == "athrow" || op == "monitorenter" || op == "monitorexit" -> {
                if (pop() == null) return null
            }
            Regex("""^[ilfd](add|sub|mul|div|rem|and|or|xor|shl|shr|ushr)$""").matches(op) ||
                op == "lcmp" || op == "fcmpl" || op == "fcmpg" || op == "dcmpl" || op == "dcmpg" -> {
                if (!pops(2)) return null; push(setOf(idx))
            }
            op == "ineg" || op == "lneg" || op == "fneg" || op == "dneg" ||
                op == "i2l" || op == "i2f" || op == "i2d" || op == "l2i" || op == "l2f" || op == "l2d" ||
                op == "f2i" || op == "f2l" || op == "f2d" || op == "d2i" || op == "d2l" || op == "d2f" ||
                op == "i2b" || op == "i2c" || op == "i2s" -> {
                if (pop() == null) return null; push(setOf(idx))
            }
            else -> return null
        }
        return Pair(stack.toList(), locals.toMap())
    }

    private fun successors(body: BytecodeModel.MethodBody, idx: Int, pcToIdx: Map<Int, Int>): List<Int> {
        val insn = body.insns[idx]
        var op = insn.op
        if (op.endsWith("_w")) op = op.dropLast(2)
        val out = mutableListOf<Int>()
        fun addTarget(pc: Int) {
            val t = pcToIdx[pc]
            if (t != null) out.add(t)
        }
        val isJump = op.startsWith("if") || op == "goto" || op == "jsr" ||
            op == "tableswitch" || op == "lookupswitch"
        if (isJump) {
            val targets = insn.operand.split(Regex("[ 	]+")).mapNotNull { it.toIntOrNull() }
            targets.forEach { addTarget(it) }
        }
        val fall = op != "goto" && op != "return" && op != "ireturn" && op != "lreturn" &&
            op != "freturn" && op != "dreturn" && op != "areturn" && op != "athrow" &&
            op != "tableswitch" && op != "lookupswitch"
        if (fall && idx + 1 < body.insns.size) out.add(idx + 1)
        return out
    }

    private fun mergeStack(old: List<Set<Int>>?, newStack: List<Set<Int>>): List<Set<Int>> {
        if (old == null) return newStack
        if (old.size == newStack.size) {
            return old.mapIndexed { i, v -> v union newStack[i] }
        }
        // JVM guarantees equal stack depth at branch targets. A size mismatch
        // here means the incoming edge carries a stale depth from a branch
        // that should have been consumed by a conditional (for example the
        // ifnull edge of a safe-call chain). Align from the top: producers
        // agree on the top values, the longer stack's surplus bottom entries
        // are dropped. This keeps the merge sound for producer tracking
        // without inventing phantom entries at the bottom.
        val size = minOf(old.size, newStack.size)
        val oldTop = old.subList(old.size - size, old.size)
        val newTop = newStack.subList(newStack.size - size, newStack.size)
        return oldTop.mapIndexed { i, v -> v union newTop[i] }
    }

    private fun mergeLocals(old: Map<Int, Set<Int>>?, newLocals: Map<Int, Set<Int>>): Map<Int, Set<Int>> {
        if (old == null) return newLocals
        val out = mutableMapOf<Int, Set<Int>>()
        val keys = old.keys union newLocals.keys
        for (k in keys) {
            out[k] = (old[k] ?: emptySet()) union (newLocals[k] ?: emptySet())
        }
        return out
    }

    /** Operand stack (producer sets) immediately BEFORE each instruction; null where unreachable/poisoned. */
    internal fun stacksBefore(body: BytecodeModel.MethodBody): List<List<Set<Int>>?> {
        val n = body.insns.size
        val result = MutableList<List<Set<Int>>?>(n) { null }
        if (n == 0) return result
        val pcToIdx = HashMap<Int, Int>()
        body.insns.forEachIndexed { idx, insn ->
            if (!pcToIdx.containsKey(insn.pc)) pcToIdx[insn.pc] = idx
        }
        val inStack = arrayOfNulls<List<Set<Int>>>(n)
        val inLocals = arrayOfNulls<Map<Int, Set<Int>>>(n)
        inStack[0] = emptyList()
        // Seed parameter locals from LVT entries live at pc 0 (slots 0..n).
        // Without this, prologue loads of parameters have no definition and
        // the interpreter poisons on the first conditional branch.
        val seedLocals = mutableMapOf<Int, Set<Int>>()
        for (entry in body.lvtEntries) {
            if (entry.startPc <= 0 && entry.endPc > 0) seedLocals.putIfAbsent(entry.slot, setOf(-2))
        }
        inLocals[0] = seedLocals
        val queue = ArrayDeque<Int>()
        queue.add(0)
        var rounds = 0
        val maxRounds = n * 60 + 100
        while (!queue.isEmpty() && rounds < maxRounds) {
            rounds++
            val idx = queue.removeFirst()
            val stack = inStack[idx] ?: continue
            val locals = inLocals[idx] ?: continue
            val flow = transfer(body, idx, stack, locals) ?: continue
            for (succ in successors(body, idx, pcToIdx)) {
                val mergedStack = mergeStack(inStack[succ], flow.first)
                val mergedLocals = mergeLocals(inLocals[succ], flow.second)
                if (mergedStack != inStack[succ] || mergedLocals != inLocals[succ]) {
                    inStack[succ] = mergedStack
                    inLocals[succ] = mergedLocals
                    queue.add(succ)
                }
            }
        }
        for (i in 0 until n) result[i] = inStack[i]
        return result
    }

    /**
     * Stack before a call: the last [argc] entries are its arguments. For
     * non-static calls the receiver sits below the arguments, so this returns
     * receiver followed by arguments; use [argOnly] for arguments alone.
     */
    internal fun argStacks(body: BytecodeModel.MethodBody, stacks: List<List<Set<Int>>?>, callIdx: Int): List<Set<Int>> {
        val stack = stacks[callIdx] ?: error("no stack state before instruction " + callIdx + " in " + body.name)
        val argc = BytecodeModel.argCount(body.insns[callIdx].comment)
        val isStatic = body.insns[callIdx].op == "invokestatic" || body.insns[callIdx].op == "invokedynamic"
        val total = argc + if (isStatic) 0 else 1
        if (stack.size < total) error("stack underflow at " + body.name + " instruction " + callIdx)
        return stack.subList(stack.size - total, stack.size)
    }

    /** Arguments only (receiver excluded) of a call. */
    internal fun argOnly(body: BytecodeModel.MethodBody, stacks: List<List<Set<Int>>?>, callIdx: Int): List<Set<Int>> {
        val withReceiver = argStacks(body, stacks, callIdx)
        val isStatic = body.insns[callIdx].op == "invokestatic" || body.insns[callIdx].op == "invokedynamic"
        return if (isStatic) withReceiver else withReceiver.drop(1)
    }

    /** Last store to [slot] at or before pc [limitPc] (the defining store of an LVT live range). */
    internal fun definingStore(body: BytecodeModel.MethodBody, slot: Int, limitPc: Int): Int {
        var found = -1
        body.insns.forEachIndexed { idx, insn ->
            if (BytecodeModel.storeSlotOf(insn) == slot && insn.pc <= limitPc) found = idx
        }
        return found
    }

    /**
     * The changed-bit for a parameter slot, derived from the method prologue:
     * the constant pushed right after Composer.changed(slot) when the compiler
     * folds the slot into the changed mask. Used to recognise remember(slot)
     * blocks without hardcoding mask numbers or parameter positions.
     */
    internal fun paramBit(body: BytecodeModel.MethodBody, slot: Int): String {
        val changedIdxs = body.insns.mapIndexed { idx, insn -> idx to insn }
            .filter { it.second.comment.contains("Composer.changed:") && !it.second.comment.contains("Composer.changed:(Z)") }
            .map { it.first }
        for (ci in changedIdxs) {
            var loads = false
            var j = ci - 1
            while (j >= maxOf(0, ci - 3)) {
                if (BytecodeModel.loadSlot(body.insns[j]) == slot) { loads = true; break }
                j--
            }
            if (!loads) continue
            var k = ci + 1
            while (k < minOf(body.insns.size, ci + 8)) {
                val insn = body.insns[k]
                val v = when {
                    insn.op.startsWith("iconst_") -> insn.op.removePrefix("iconst_")
                    insn.op == "bipush" || insn.op == "sipush" -> insn.operand
                    else -> null
                }
                if (v != null) return v
                k++
            }
        }
        error("changed-bit for slot " + slot + " not found in prologue of " + body.name)
    }

    /** remember(slot) mask events: push-any / iand / push-bit / if_icmp* sequences. */
    internal fun maskEvents(body: BytecodeModel.MethodBody, bit: String): List<Int> {
        val out = mutableListOf<Int>()
        for (i in 0 until body.insns.size - 3) {
            val a = body.insns[i]
            val b = body.insns[i + 1]
            val c = body.insns[i + 2]
            val d = body.insns[i + 3]
            val bitOk = (c.op == "iconst_" + bit) || ((c.op == "sipush" || c.op == "bipush") && c.operand == bit)
            val maskOk = (a.op == "bipush" || a.op == "sipush") && b.op == "iand"
            if (maskOk && bitOk && d.op.startsWith("if_icmp")) out.add(i)
        }
        return out
    }
}
