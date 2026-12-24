package ru.thepirate.bunny.data

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Проводка синхронизации: методы контроллеров и Activity действительно вызывают нужные цели.
 * Тест идёт по графу вызовов всех исходников, поэтому честный вынос в helper-файл и
 * переименование методов не ломают проверку. Получатель вызова сверяется с типом и
 * областью видимости: локальная заглушка с именем поля не засчитывается.
 */
class RcChatSyncWiringTest {
    private val root = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/java/ru/thepirate/bunny/data/RcChatController.kt").isFile }
        ?: error("source root not found")

    private data class Method(
        val file: String,
        val name: String,
        val params: String,
        val body: String,
    )

    private val sources = HashMap<String, String>()

    private fun source(relative: String): String = sources.getOrPut(relative) {
        File(root, relative).readText()
    }

    private fun stripCommentsAndStrings(source: String): String {
        val out = StringBuilder(source.length)
        var i = 0
        while (i < source.length) {
            val c = source[i]
            val next = if (i + 1 < source.length) source[i + 1] else '\u0000'
            when {
                c == '/' && next == '/' -> {
                    while (i < source.length && source[i] != '\n') i++
                }
                c == '/' && next == '*' -> {
                    i += 2
                    while (i + 1 < source.length && !(source[i] == '*' && source[i + 1] == '/')) i++
                    i += 2
                }
                source.startsWith("\"\"\"", i) -> {
                    i += 3
                    while (i + 2 < source.length && !source.startsWith("\"\"\"", i)) i++
                    i += 3
                }
                c == '"' -> {
                    i++
                    while (i < source.length) {
                        val ch = source[i]
                        if (ch == '\\') {
                            i += 2
                        } else if (ch == '"') {
                            i++
                            break
                        } else {
                            i++
                        }
                    }
                }
                c == '\'' -> {
                    i++
                    while (i < source.length) {
                        val ch = source[i]
                        if (ch == '\\') {
                            i += 2
                        } else if (ch == '\'') {
                            i++
                            break
                        } else {
                            i++
                        }
                    }
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun matching(stripped: String, openIndex: Int, open: Char, close: Char): Int {
        var depth = 0
        var i = openIndex
        while (i < stripped.length) {
            when (stripped[i]) {
                open -> depth++
                close -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        return -1
    }

    private fun methods(file: String, source: String): List<Method> {
        val stripped = stripCommentsAndStrings(source)
        val result = ArrayList<Method>()
        val pattern = Regex("""\bfun\s+(?:<[^>]+>\s+)?(?:[\w.]+\.)?(\w+)\s*\(""")
        var searchFrom = 0
        while (searchFrom < stripped.length) {
            val match = pattern.find(stripped, searchFrom) ?: break
            val name = match.groupValues[1]
            val openParen = stripped.indexOf('(', match.range.first)
            val closeParen = matching(stripped, openParen, '(', ')')
            if (closeParen < 0) {
                searchFrom = match.range.last + 1
                continue
            }
            val params = stripped.substring(openParen + 1, closeParen)
            var index = closeParen + 1
            var paren = 0
            var angle = 0
            var bodyStart = -1
            var bodyEnd = -1
            while (index < stripped.length) {
                val c = stripped[index]
                if (c == '(') paren++
                if (c == ')') paren--
                if (c == '<') angle++
                if (c == '>') angle = maxOf(0, angle - 1)
                if (paren == 0 && angle == 0 && c == '{') {
                    val end = matching(stripped, index, '{', '}')
                    if (end > index) {
                        bodyStart = index + 1
                        bodyEnd = end
                    }
                    break
                }
                if (paren == 0 && angle == 0 && c == '=' &&
                    (index == 0 || stripped[index - 1] !in "!<>=") &&
                    (index + 1 >= stripped.length || stripped[index + 1] != '=')
                ) {
                    var start = index + 1
                    while (start < stripped.length && stripped[start].isWhitespace()) start++
                    var j = start
                    var depth = 0
                    while (j < stripped.length) {
                        val ch = stripped[j]
                        if (ch == '{' || ch == '(' || ch == '[') depth++
                        if (ch == '}' || ch == ')' || ch == ']') {
                            if (depth == 0) break
                            depth--
                        }
                        if (ch == '\n' && depth == 0) break
                        j++
                    }
                    bodyStart = start
                    bodyEnd = j
                    break
                }
                if (c == '\n' || c == ';') break
                index++
            }
            if (bodyStart >= 0 && bodyEnd > bodyStart) {
                result.add(Method(file, name, params, stripped.substring(bodyStart, bodyEnd)))
            }
            searchFrom = maxOf(match.range.last + 1, bodyEnd + 1)
        }
        return result
    }

    private val allMethods: List<Method> by lazy {
        val dir = File(root, "src/main/java")
        dir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .flatMap { file ->
                val relative = file.relativeTo(root).path.replace('\\', '/')
                methods(relative, source(relative))
            }
            .toList()
    }

    private val byName: Map<String, List<Method>> by lazy { allMethods.groupBy { it.name } }

    private val methodsByFile: Map<String, List<Method>> by lazy { allMethods.groupBy { it.file } }

    private fun methodIn(relative: String, name: String): Method =
        methodsByFile[relative].orEmpty().firstOrNull { it.name == name }
            ?: error("method $name not found in $relative")

    private fun reachable(entry: Method): List<Method> {
        val visited = HashSet<Method>()
        val queue = ArrayDeque<Method>()
        queue.add(entry)
        val bodies = ArrayList<Method>()
        while (queue.isNotEmpty()) {
            val method = queue.removeFirst()
            if (!visited.add(method)) continue
            bodies.add(method)
            Regex("""\b([A-Za-z_]\w*)\s*\(""").findAll(method.body).forEach { call ->
                byName[call.groupValues[1]].orEmpty().forEach { callee ->
                    if (callee !in visited) queue.add(callee)
                }
            }
        }
        return bodies
    }

    private fun reachable(relative: String, name: String): List<Method> =
        reachable(methodIn(relative, name))

    private fun declaredReceivers(relative: String, type: String): Set<String> {
        val stripped = stripCommentsAndStrings(source(relative))
        val names = HashSet<String>()
        val escaped = Regex.escape(type)
        Regex("""\b(?:val|var)\s+(\w+)\s*(?::\s*$escaped\??(?!\w))?\s*=\s*$escaped\s*\(""")
            .findAll(stripped).forEach { names.add(it.groupValues[1]) }
        Regex("""\b(\w+)\s*:\s*$escaped\??(?!\w)""")
            .findAll(stripped).forEach { names.add(it.groupValues[1]) }
        return names
    }

    private data class LocalDecl(val name: String, val type: String?, val init: String)

    private fun receiverNames(method: Method, type: String): Set<String> {
        val escaped = Regex.escape(type)
        val base = declaredReceivers(method.file, type).toMutableSet()
        val typedParam = Regex("""\b(\w+)\s*:\s*$escaped\??(?!\w)""")
        typedParam.findAll(method.params).forEach { base.add(it.groupValues[1]) }
        val typedParams = typedParam.findAll(method.params).map { it.groupValues[1] }.toSet()
        Regex("""(?:^|,)\s*(\w+)\s*:""").findAll(method.params).forEach { param ->
            val name = param.groupValues[1]
            if (name !in typedParams) base.remove(name)
        }
        val declRegex = Regex("""\b(?:val|var)\s+(\w+)\s*(?::\s*([^=\n]+?))?\s*=\s*([^\n;]*)""")
        val decls = declRegex.findAll(method.body).map {
            val rawType = it.groupValues[2].trim()
            LocalDecl(it.groupValues[1], rawType.ifEmpty { null }, it.groupValues[3].trim())
        }.toList()
        val valid = base.toMutableSet()
        val aliases = HashMap<String, Pair<Boolean, String>>()
        decls.forEach { decl ->
            val typed = decl.type != null &&
                Regex("""(?:^|[^\w])$escaped(?:[^\w]|$)""").containsMatchIn(decl.type)
            val constructed = Regex("""^$escaped\s*\(""").containsMatchIn(decl.init)
            if (typed || constructed) {
                valid.add(decl.name)
            } else {
                valid.remove(decl.name)
                val alias = Regex("""^(?:(this)\s*\.\s*)?([A-Za-z_]\w*)\s*$""").find(decl.init)
                if (alias != null) {
                    aliases[decl.name] = alias.groupValues[1].isNotEmpty() to alias.groupValues[2]
                }
            }
        }
        var changed = true
        while (changed) {
            changed = false
            aliases.forEach { (name, target) ->
                val resolved = target.second in valid || (target.first && target.second in base)
                if (resolved && valid.add(name)) changed = true
            }
        }
        return valid
    }

    private fun callsOnReceiver(bodies: List<Method>, type: String, method: String): Boolean {
        val escapedMethod = Regex.escape(method)
        return bodies.any { body ->
            val receivers = receiverNames(body, type)
            if (receivers.isEmpty()) {
                false
            } else {
                val alternatives = receivers.joinToString("|") { Regex.escape(it) }
                Regex("""\b(?:$alternatives)\s*\.\s*$escapedMethod\s*\(""")
                    .containsMatchIn(body.body)
            }
        }
    }

    private fun callsName(bodies: List<Method>, method: String): Boolean {
        val escapedMethod = Regex.escape(method)
        return bodies.any { Regex("""\b$escapedMethod\s*\(""").containsMatchIn(it.body) }
    }

    private fun catchBlocks(body: String): List<String> {
        val result = ArrayList<String>()
        val regex = Regex("""\bcatch\s*\(""")
        var from = 0
        while (from < body.length) {
            val match = regex.find(body, from) ?: break
            val open = body.indexOf('(', match.range.first)
            val close = matching(body, open, '(', ')')
            if (close < 0) break
            var i = close + 1
            while (i < body.length && body[i].isWhitespace()) i++
            if (i < body.length && body[i] == '{') {
                val end = matching(body, i, '{', '}')
                if (end > i) {
                    result.add(body.substring(i + 1, end))
                    from = end + 1
                } else {
                    break
                }
            } else {
                from = close + 1
            }
        }
        return result
    }

    private fun callArguments(body: String, name: String): List<List<String>> {
        val result = ArrayList<List<String>>()
        val escapedName = Regex.escape(name)
        val regex = Regex("""\b$escapedName\s*\(""")
        var from = 0
        while (from < body.length) {
            val match = regex.find(body, from) ?: break
            val open = body.indexOf('(', match.range.first)
            val close = matching(body, open, '(', ')')
            if (close < 0) break
            val inner = body.substring(open + 1, close)
            val args = ArrayList<String>()
            var depth = 0
            var start = 0
            var i = 0
            while (i < inner.length) {
                when (inner[i]) {
                    '(', '[', '{' -> depth++
                    ')', ']', '}' -> depth--
                    ',' -> if (depth == 0) {
                        args.add(inner.substring(start, i).trim())
                        start = i + 1
                    }
                }
                i++
            }
            val tail = inner.substring(start).trim()
            if (tail.isNotEmpty() || args.isNotEmpty()) args.add(tail)
            result.add(args)
            from = close + 1
        }
        return result
    }

    private companion object {
        const val RC_CHAT = "src/main/java/ru/thepirate/bunny/data/RcChatController.kt"
        const val BUNNY = "src/main/java/ru/thepirate/bunny/data/BunnyController.kt"
        const val RC = "src/main/java/ru/thepirate/bunny/data/RcController.kt"
        const val ACTIVITY = "src/main/java/ru/thepirate/bunny/MainActivity.kt"
    }

    @Test
    fun remoteChatControllerWiresOpenLeaveEnsureAndReset() {
        val rc = source(RC_CHAT)
        val stripped = stripCommentsAndStrings(rc)
        assertTrue("sync engine is constructed", Regex("""=\s*RcChatSync\s*\(""").containsMatchIn(stripped))
        assertTrue("sync gateway is constructed", stripped.contains("RcSyncGateway"))
        assertTrue("sync reads dialog metadata", Regex("""api\s*\.\s*getSession\s*\(""").containsMatchIn(stripped))
        assertTrue("sync reads dialog pages", Regex("""api\s*\.\s*listMessages\s*\(""").containsMatchIn(stripped))

        val visible = reachable(RC_CHAT, "setConversationVisible")
        assertTrue("visible enter starts sync", callsOnReceiver(visible, "RcChatSync", "onVisible"))

        val hidden = reachable(RC_CHAT, "clearConversationVisible")
        assertTrue("hiding stops sync", callsOnReceiver(hidden, "RcChatSync", "onHidden"))

        val ensure = reachable(RC_CHAT, "ensureConversationLoaded")
        assertTrue("loaded conversation requests fresh sync", callsOnReceiver(ensure, "RcChatSync", "requestSync"))
        assertTrue("empty conversation still loads history", callsName(ensure, "loadHistory"))

        val reset = reachable(RC_CHAT, "reset")
        assertTrue("logout resets sync", callsOnReceiver(reset, "RcChatSync", "reset"))
    }

    @Test
    fun bunnyControllerAndActivityHookAppLifecycle() {
        val refresh = reachable(BUNNY, "refreshPcState")
        assertTrue("bindings refreshed", callsOnReceiver(refresh, "RcController", "loadBindings"))
        assertTrue("catalog refreshed", callsOnReceiver(refresh, "RcChatController", "refreshSessions"))

        val resumed = reachable(ACTIVITY, "onResume")
        assertTrue("resume refreshes PC state", callsName(resumed, "refreshPcState"))
        assertTrue("resume reaches chat sync resume", callsOnReceiver(resumed, "RcChatSync", "resume"))

        val background = reachable(ACTIVITY, "onStop")
        assertTrue("stop reaches chat sync pause", callsOnReceiver(background, "RcChatSync", "pause"))
    }

    @Test
    fun bindingsFailurePathKeepsLastStatusForQuietRefresh() {
        val load = reachable(RC, "loadBindings")
        val quietNames = load.flatMap { method ->
            Regex(
                """\b(?:val|var)\s+(\w+)\s*(?::\s*[^=\n]+)?=\s*(?:this\s*\.\s*)?state\s*\.\s*isQuietBindingsRefresh\s*\(\s*\)""",
            ).findAll(method.body).map { it.groupValues[1] }.toList()
        }.toSet()
        assertTrue("loadBindings computes quiet refresh flag", quietNames.isNotEmpty())
        val failureCalls = load.flatMap { method ->
            catchBlocks(method.body).flatMap { catchBody -> callArguments(catchBody, "bindingsLoadFailed") }
        }
        assertTrue("bindingsLoadFailed is called from catch branch", failureCalls.isNotEmpty())
        assertTrue(
            "bindingsLoadFailed receives quiet flag",
            failureCalls.any { args -> args.size >= 2 && args[1].trim() in quietNames },
        )
    }

    @Test
    fun screensShowRemoteStatusAndRefreshPcStateOnEnter() {
        val screen = stripCommentsAndStrings(
            source("src/main/java/ru/thepirate/bunny/ui/ConversationScreen.kt"),
        )
        assertTrue("remote running flag rendered", Regex("""\.remoteRunning\b""").containsMatchIn(screen))
        assertTrue("remote waiting row rendered", Regex("""RemoteWaitingRow\s*\(""").containsMatchIn(screen))
        val chatScreen = stripCommentsAndStrings(
            source("src/main/java/ru/thepirate/bunny/ui/ChatScreen.kt"),
        )
        assertTrue(
            "main chat entry refreshes PC state",
            Regex("""refreshPcState\s*\(""").containsMatchIn(chatScreen),
        )
        listOf("ProjectsScreen.kt", "WorkbenchScreen.kt").forEach { file ->
            val text = stripCommentsAndStrings(
                source("src/main/java/ru/thepirate/bunny/ui/" + file),
            )
            assertTrue(file + " refreshes bindings", Regex("""loadBindings\s*\(""").containsMatchIn(text))
            assertTrue(file + " reloads catalog", Regex("""loadSessions\s*\(""").containsMatchIn(text))
        }
    }
}
