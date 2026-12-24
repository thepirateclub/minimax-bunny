package ru.thepirate.bunny.data

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Проводка синхронизации: контроллер и Activity действительно вызывают движок
 * на открытии, возврате в приложение, уходе в фон и смене видимого диалога.
 */
class RcChatSyncWiringTest {
    private val root = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/java/ru/thepirate/bunny/data/RcChatController.kt").isFile }
        ?: error("source root not found")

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
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun functionBody(source: String, name: String): String {
        val stripped = stripCommentsAndStrings(source)
        val match = Regex("""\bfun\s+""" + Regex.escape(name) + """\s*\(""").find(stripped)
            ?: error("function " + name + " not found")
        var index = stripped.indexOf('{', match.range.last + 1)
        require(index >= 0) { "block body of " + name + " not found" }
        val start = index
        var depth = 0
        while (index < stripped.length) {
            when (stripped[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return stripped.substring(start + 1, index)
                }
            }
            index++
        }
        error("unbalanced braces in " + name)
    }

    private fun hasCall(body: String, pattern: String): Boolean =
        Regex(pattern).containsMatchIn(body)

    @Test
    fun remoteChatControllerWiresOpenReturnLeaveAndBackground() {
        val rc = source("src/main/java/ru/thepirate/bunny/data/RcChatController.kt")
        val stripped = stripCommentsAndStrings(rc)
        assertTrue("sync engine is constructed", hasCall(stripped, """RcChatSync\s*\("""))
        assertTrue("sync gateway is constructed", hasCall(stripped, """object\s*:\s*RcSyncGateway"""))
        assertTrue("sync reads dialog metadata", hasCall(stripped, """api\.getSession\s*\("""))
        assertTrue("sync reads dialog pages", hasCall(stripped, """api\.listMessages\s*\("""))

        val visible = functionBody(rc, "setConversationVisible")
        assertTrue("visible enter recorded", hasCall(visible, """\bvisibility\.enter\s*\(\s*key\s*\)"""))
        assertTrue("visible enter starts sync", hasCall(visible, """\bsync\.onVisible\s*\("""))
        assertTrue("busy wait still resumed", hasCall(visible, """\bsendFlow\.resumeOnVisible\s*\(\s*key\s*\)"""))

        val hidden = functionBody(rc, "clearConversationVisible")
        assertTrue("hiding stops sync", hasCall(hidden, """\bsync\.onHidden\s*\(\s*key\s*\)"""))
        assertTrue("hiding keeps busy send pause", hasCall(hidden, """\bsendFlow\.onHidden\s*\(\s*key\s*\)"""))

        val ensure = functionBody(rc, "ensureConversationLoaded")
        assertTrue("loaded conversation requests fresh sync", hasCall(ensure, """\bsync\.requestSync\s*\("""))
        assertTrue("empty conversation still loads history", hasCall(ensure, """\bloadHistory\s*\(\s*key\s*,\s*sessionId\s*\)"""))

        val reset = functionBody(rc, "reset")
        assertTrue("logout resets sync", hasCall(reset, """\bsync\.reset\s*\(\s*\)"""))

        val resumed = functionBody(rc, "onAppResumed")
        assertTrue("app resume resumes sync", hasCall(resumed, """\bsync\.resume\s*\(\s*\)"""))
        val background = functionBody(rc, "onAppBackgrounded")
        assertTrue("app background pauses sync", hasCall(background, """\bsync\.pause\s*\(\s*\)"""))
    }

    @Test
    fun bunnyControllerAndActivityHookAppLifecycle() {
        val controller = source("src/main/java/ru/thepirate/bunny/data/BunnyController.kt")
        val refresh = functionBody(controller, "refreshPcState")
        assertTrue("bindings refreshed", hasCall(refresh, """\brc\.loadBindings\s*\(\s*\)"""))
        assertTrue("catalog refreshed", hasCall(refresh, """\brcChat\.refreshSessions\s*\(\s*\)"""))
        val resumed = functionBody(controller, "onAppResumed")
        assertTrue("resume refreshes PC state", hasCall(resumed, """\brefreshPcState\s*\(\s*\)"""))
        assertTrue("resume resumes chat sync", hasCall(resumed, """\brcChat\.onAppResumed\s*\(\s*\)"""))
        val background = functionBody(controller, "onAppBackgrounded")
        assertTrue("background pauses chat sync", hasCall(background, """\brcChat\.onAppBackgrounded\s*\(\s*\)"""))

        val activity = source("src/main/java/ru/thepirate/bunny/MainActivity.kt")
        val onResume = functionBody(activity, "onResume")
        assertTrue(
            "MainActivity onResume notifies controller",
            hasCall(onResume, """BunnyController\.get\s*\(\s*this\s*\)\.onAppResumed\s*\(\s*\)"""),
        )
        val onStop = functionBody(activity, "onStop")
        assertTrue(
            "MainActivity onStop notifies controller",
            hasCall(onStop, """BunnyController\.get\s*\(\s*this\s*\)\.onAppBackgrounded\s*\(\s*\)"""),
        )
    }

    @Test
    fun screensShowRemoteStatusAndRefreshPcStateOnEnter() {
        val screen = source("src/main/java/ru/thepirate/bunny/ui/ConversationScreen.kt")
        val stripped = stripCommentsAndStrings(screen)
        assertTrue("remote running flag rendered", hasCall(stripped, """\bstate\.remoteRunning\b"""))
        assertTrue("remote waiting row rendered", hasCall(stripped, """RemoteWaitingRow\s*\("""))
        val chatScreen = source("src/main/java/ru/thepirate/bunny/ui/ChatScreen.kt")
        assertTrue(
            "main chat entry refreshes PC state",
            hasCall(stripCommentsAndStrings(chatScreen), """controller\.refreshPcState\s*\(\s*\)"""),
        )
        val projects = source("src/main/java/ru/thepirate/bunny/ui/ProjectsScreen.kt")
        assertTrue(
            "projects entry refreshes bindings",
            hasCall(stripCommentsAndStrings(projects), """controller\.rc\.loadBindings\s*\(\s*\)"""),
        )
        assertTrue(
            "projects entry reloads catalog",
            hasCall(stripCommentsAndStrings(projects), """rcChat\.loadSessions\s*\(\s*\)"""),
        )
    }
}
