package ru.thepirate.bunny.data

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Проводка синхронизации: методы контроллеров и Activity действительно вызывают нужные цели.
 * Проверка не привязана к имени поля движка, к локальным переменным и к порядку независимых
 * вызовов; вызов из helper-метода того же файла засчитывается через граф вызовов.
 */
class RcChatSyncWiringTest {
    private val root = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/java/ru/thepirate/bunny/data/RcChatController.kt").isFile }
        ?: error("source root not found")

    private data class Method(val name: String, val body: String)

    private fun source(relative: String): String = File(root, relative).readText()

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

    private fun methods(source: String): List<Method> {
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
                result.add(Method(name, stripped.substring(bodyStart, bodyEnd)))
            }
            searchFrom = maxOf(match.range.last + 1, bodyEnd + 1)
        }
        return result
    }

    private fun reachableBodies(all: List<Method>, entry: String): List<String> {
        val byName = all.groupBy { it.name }
        val visited = HashSet<String>()
        val queue = ArrayDeque<String>()
        queue.add(entry)
        val bodies = ArrayList<String>()
        while (queue.isNotEmpty()) {
            val name = queue.removeFirst()
            if (!visited.add(name)) continue
            byName[name].orEmpty().forEach { method ->
                bodies.add(method.body)
                Regex("""\b([A-Za-z_]\w*)\s*\(""").findAll(method.body).forEach { call ->
                    val callee = call.groupValues[1]
                    if (callee in byName && callee != name && callee !in visited) queue.add(callee)
                }
            }
        }
        return bodies
    }

    private fun fieldsInitializedWith(source: String, pattern: String): Set<String> =
        Regex(pattern).findAll(stripCommentsAndStrings(source))
            .map { it.groupValues[1] }
            .toSet()

    private fun receiverNames(bodies: List<String>, fields: Set<String>): Set<String> {
        val names = fields.toMutableSet()
        var changed = true
        val declaration = Regex(
            """\b(?:val|var)\s+(\w+)\s*(?::\s*[^=\n]+)?=\s*(?:this\s*\.\s*)?([A-Za-z_]\w*)\b""",
        )
        while (changed) {
            changed = false
            bodies.forEach { body ->
                declaration.findAll(body).forEach { decl ->
                    val variable = decl.groupValues[1]
                    val target = decl.groupValues[2]
                    if (target in names && names.add(variable)) changed = true
                }
            }
        }
        return names
    }

    private fun callsOnReceiver(bodies: List<String>, fields: Set<String>, method: String): Boolean {
        if (fields.isEmpty()) return false
        val receivers = receiverNames(bodies, fields)
        val alternatives = receivers.joinToString("|") { Regex.escape(it) }
        val pattern = Regex("""\b(?:$alternatives)\s*\.\s*${Regex.escape(method)}\s*\(""")
        return bodies.any { pattern.containsMatchIn(it) }
    }

    private fun callsLocal(bodies: List<String>, method: String): Boolean =
        bodies.any { Regex("""(?<![.\w])(?:this\s*\.\s*)?${Regex.escape(method)}\s*\(""").containsMatchIn(it) }

    private fun callsName(bodies: List<String>, method: String): Boolean =
        bodies.any { Regex("""\b${Regex.escape(method)}\s*\(""").containsMatchIn(it) }

    private fun bunnyControllerReceivers(source: String): Set<String> {
        val stripped = stripCommentsAndStrings(source)
        val names = HashSet<String>()
        Regex(
            """\b(?:val|var)\s+(\w+)\s*(?::\s*BunnyController\s*)?=\s*(?:by\s+lazy\s*\{\s*)?BunnyController\s*\.\s*get\s*\(""",
        ).findAll(stripped).forEach { names.add(it.groupValues[1]) }
        Regex("""\b(\w+)\s*:\s*BunnyController\b""").findAll(stripped).forEach {
            names.add(it.groupValues[1])
        }
        return names
    }

    private fun callsOnBunnyController(bodies: List<String>, receivers: Set<String>, method: String): Boolean {
        val direct = Regex(
            """BunnyController\s*\.\s*get\s*\([^()\n]*\)\s*\.\s*${Regex.escape(method)}\s*\(""",
        )
        if (bodies.any { direct.containsMatchIn(it) }) return true
        return receivers.any { receiver ->
            val pattern = Regex("""\b${Regex.escape(receiver)}\s*\.\s*${Regex.escape(method)}\s*\(""")
            bodies.any { pattern.containsMatchIn(it) }
        }
    }

    @Test
    fun remoteChatControllerWiresOpenReturnLeaveAndBackground() {
        val rc = source("src/main/java/ru/thepirate/bunny/data/RcChatController.kt")
        val stripped = stripCommentsAndStrings(rc)
        val all = methods(rc)
        val syncFields = fieldsInitializedWith(
            rc,
            """\b(?:val|var)\s+(\w+)\s*(?::\s*RcChatSync\s*)?=\s*RcChatSync\s*\(""",
        )
        assertTrue("sync engine is constructed", syncFields.isNotEmpty())
        assertTrue("sync gateway is constructed", stripped.contains("RcSyncGateway"))
        assertTrue("sync reads dialog metadata", Regex("""api\s*\.\s*getSession\s*\(""").containsMatchIn(stripped))
        assertTrue("sync reads dialog pages", Regex("""api\s*\.\s*listMessages\s*\(""").containsMatchIn(stripped))

        val visible = reachableBodies(all, "setConversationVisible")
        assertTrue("visible enter starts sync", callsOnReceiver(visible, syncFields, "onVisible"))

        val hidden = reachableBodies(all, "clearConversationVisible")
        assertTrue("hiding stops sync", callsOnReceiver(hidden, syncFields, "onHidden"))

        val ensure = reachableBodies(all, "ensureConversationLoaded")
        assertTrue("loaded conversation requests fresh sync", callsOnReceiver(ensure, syncFields, "requestSync"))
        assertTrue("empty conversation still loads history", callsLocal(ensure, "loadHistory"))

        val reset = reachableBodies(all, "reset")
        assertTrue("logout resets sync", callsOnReceiver(reset, syncFields, "reset"))

        val resumed = reachableBodies(all, "onAppResumed")
        assertTrue("app resume resumes sync", callsOnReceiver(resumed, syncFields, "resume"))
        val background = reachableBodies(all, "onAppBackgrounded")
        assertTrue("app background pauses sync", callsOnReceiver(background, syncFields, "pause"))
    }

    @Test
    fun bunnyControllerAndActivityHookAppLifecycle() {
        val controller = source("src/main/java/ru/thepirate/bunny/data/BunnyController.kt")
        val controllerMethods = methods(controller)
        val rcFields = fieldsInitializedWith(
            controller,
            """\b(?:val|var)\s+(\w+)\s*(?::\s*RcController\s*)?=\s*RcController\s*\(""",
        )
        val chatFields = fieldsInitializedWith(
            controller,
            """\b(?:val|var)\s+(\w+)\s*(?::\s*RcChatController\s*)?=\s*RcChatController\s*\(""",
        )
        assertTrue("remote control field found", rcFields.isNotEmpty())
        assertTrue("remote chat field found", chatFields.isNotEmpty())

        val refresh = reachableBodies(controllerMethods, "refreshPcState")
        assertTrue("bindings refreshed", callsOnReceiver(refresh, rcFields, "loadBindings"))
        assertTrue("catalog refreshed", callsOnReceiver(refresh, chatFields, "refreshSessions"))
        val resumed = reachableBodies(controllerMethods, "onAppResumed")
        assertTrue("resume refreshes PC state", callsLocal(resumed, "refreshPcState"))
        assertTrue("resume resumes chat sync", callsOnReceiver(resumed, chatFields, "onAppResumed"))
        val background = reachableBodies(controllerMethods, "onAppBackgrounded")
        assertTrue("background pauses chat sync", callsOnReceiver(background, chatFields, "onAppBackgrounded"))

        val activity = source("src/main/java/ru/thepirate/bunny/MainActivity.kt")
        val activityMethods = methods(activity)
        val receivers = bunnyControllerReceivers(activity)
        val onResume = reachableBodies(activityMethods, "onResume")
        assertTrue(
            "MainActivity onResume notifies controller",
            callsOnBunnyController(onResume, receivers, "onAppResumed"),
        )
        val onStop = reachableBodies(activityMethods, "onStop")
        assertTrue(
            "MainActivity onStop notifies controller",
            callsOnBunnyController(onStop, receivers, "onAppBackgrounded"),
        )
    }

    @Test
    fun bindingsFailurePathKeepsLastStatusForQuietRefresh() {
        val rc = source("src/main/java/ru/thepirate/bunny/data/RcController.kt")
        val all = methods(rc)
        val load = reachableBodies(all, "loadBindings")
        assertTrue(
            "loadBindings failure goes through quiet-aware transition",
            callsName(load, "bindingsLoadFailed"),
        )
        assertTrue("loadBindings quiet check is used", callsOnReceiver(load, setOf("state"), "isQuietBindingsRefresh"))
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
