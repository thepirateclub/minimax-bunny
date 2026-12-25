package ru.thepirate.bunny.ui

import org.json.JSONArray
import org.json.JSONObject
import ru.thepirate.bunny.data.ChatToolCall

/** Вариант ответа из вызова ask_user: только реальные поля вопроса. */
data class QuestionOption(
    val label: String,
    val description: String,
    val recommended: Boolean,
)

/** Один вопрос из вызова ask_user. */
data class QuestionStep(
    val id: String,
    val header: String,
    val question: String,
    val description: String,
    val options: List<QuestionOption>,
)

/** Вопрос Bunny, который можно показать карточкой с вариантами. */
data class QuestionPrompt(
    val title: String,
    val steps: List<QuestionStep>,
)

/** Запись ответа: вопрос и выбранный вариант (или честное «без ответа»). */
data class QuestionAnswer(
    val question: String,
    val answer: String,
    val skipped: Boolean = false,
)

internal data class ParsedQuestionnaireAnswer(
    val entries: List<QuestionAnswer>,
    val readable: Boolean,
    val consumedAfter: Int,
)

internal data class QaParseResult(
    val entries: List<QuestionAnswer>,
    val consumed: Int,
)

private val QA_ESCAPE = Regex("\\\\([\\\\\u0060*_\\[~])")
private val QA_PARAGRAPH_END = Regex("\\n\\s*\\n")
private val QA_ANSWER_MARK = "\nA: "
private val QA_QUESTION_MARK = "Q: "
private val XML_ANSWERS = Regex("(?is)<answers\\b[^>]*>([\\s\\S]*?)</answers\\s*>")
private val XML_ANSWER = Regex("(?is)<answer\\b[^>]*>([\\s\\S]*?)</answer\\s*>")
private val XML_SELECTED_OPTIONS = Regex("(?is)<selectedOptions\\b[^>]*>([\\s\\S]*?)</selectedOptions\\s*>")
private val XML_ITEM = Regex("(?is)<item\\b[^>]*>([\\s\\S]*?)</item\\s*>")

/** Вызов инструмента ask_user: по нему строится карточка вопроса. */
internal fun isAskUserTool(call: ChatToolCall): Boolean =
    call.name.trim().equals("ask_user", ignoreCase = true)

/**
 * Разбор аргументов ask_user: реальные поля mode, title, steps (id, header, question,
 * description, options с label, description, recommended). Выдуманных полей нет.
 */
internal fun parseAskUserPrompt(call: ChatToolCall): QuestionPrompt? {
    if (!isAskUserTool(call)) return null
    val args = call.args?.trim().orEmpty()
    if (args.isEmpty() || args.length > 200_000) return null
    val json = try {
        JSONObject(args)
    } catch (e: Exception) {
        return null
    }
    val title = json.optString("title").trim()
    val stepsArray = json.optJSONArray("steps") ?: return null
    val steps = ArrayList<QuestionStep>()
    for (index in 0 until stepsArray.length()) {
        val item = stepsArray.optJSONObject(index) ?: continue
        val optionsArray = item.optJSONArray("options") ?: continue
        val options = ArrayList<QuestionOption>()
        for (optionIndex in 0 until optionsArray.length()) {
            val option = optionsArray.optJSONObject(optionIndex) ?: continue
            val label = option.optString("label").trim()
            if (label.isEmpty()) continue
            options.add(
                QuestionOption(
                    label = label,
                    description = option.optString("description").trim(),
                    recommended = option.optBoolean("recommended", false),
                ),
            )
        }
        if (options.isEmpty()) continue
        val header = item.optString("header").trim()
        val question = item.optString("question").trim().ifEmpty { header }
        if (question.isEmpty()) continue
        steps.add(
            QuestionStep(
                id = item.optString("id").trim(),
                header = header,
                question = question,
                description = item.optString("description").trim(),
                options = options,
            ),
        )
    }
    if (steps.isEmpty()) return null
    return QuestionPrompt(title, steps)
}

/** Обычный текст ответа для выбранного варианта: главный диалог Bunny понимает формат Q/A. */
internal fun questionAnswerText(step: QuestionStep, option: QuestionOption): String =
    "Q: " + step.question + "\nA: " + option.label

/** Ключ выбранного ответа для повтора нажатий в пределах экрана. */
internal fun questionAnswerKey(messageId: String, toolCallId: String, step: QuestionStep): String =
    messageId + "|" + toolCallId + "|" + step.id.ifBlank { step.question }

/** Разбор абзацев «Q: … / A: …» с позиции [start]; лишний текст не съедается. */
internal fun parseQaPairsAt(source: String, start: Int): QaParseResult {
    if (start < 0 || start > source.length || !source.startsWith(QA_QUESTION_MARK, start)) {
        return QaParseResult(emptyList(), 0)
    }
    val entries = ArrayList<QuestionAnswer>()
    var position = start
    var consumedEnd = start
    while (position < source.length) {
        val boundary = QA_PARAGRAPH_END.find(source, position)
        val end = boundary?.range?.first ?: source.length
        val paragraph = source.substring(position, end)
        val answerMark = paragraph.indexOf(QA_ANSWER_MARK)
        if (!paragraph.startsWith(QA_QUESTION_MARK) || answerMark < 0) break
        val question = unescapeQa(paragraph.substring(QA_QUESTION_MARK.length, answerMark).trimEnd()).trim()
        val answer = unescapeQa(paragraph.substring(answerMark + QA_ANSWER_MARK.length).trim())
        if (question.isNotEmpty()) {
            entries.add(QuestionAnswer(question = question, answer = answer, skipped = answer.isEmpty()))
        }
        consumedEnd = end
        if (boundary == null) break
        position = boundary.range.last + 1
        if (position >= source.length) break
    }
    return QaParseResult(entries, (consumedEnd - start).coerceAtLeast(0))
}

/** Весь текст является только парами «Q: … / A: …» - показываем плашкой ответа. */
internal fun parseFullQaPairs(text: String): List<QuestionAnswer>? {
    val trimmed = text.trim()
    if (!trimmed.startsWith(QA_QUESTION_MARK)) return null
    val parsed = parseQaPairsAt(trimmed, 0)
    if (parsed.entries.isEmpty()) return null
    if (trimmed.substring(parsed.consumed).isNotBlank()) return null
    return parsed.entries
}

/** Разбор блока <questionnaire-response> и следующего за ним текста Q/A. */
internal fun parseQuestionnaireAnswerBlock(inner: String, after: String): ParsedQuestionnaireAnswer {
    var skip = 0
    while (skip < after.length && after[skip].isWhitespace()) skip++
    if (after.startsWith(QA_QUESTION_MARK, skip)) {
        val qa = parseQaPairsAt(after, skip)
        if (qa.entries.isNotEmpty()) {
            return ParsedQuestionnaireAnswer(qa.entries, true, skip + qa.consumed)
        }
    }
    val structured = parseXmlAnswers(inner) ?: parseJsonAnswers(inner)
    if (!structured.isNullOrEmpty()) {
        return ParsedQuestionnaireAnswer(structured, true, 0)
    }
    return ParsedQuestionnaireAnswer(emptyList(), false, 0)
}

/** Уже данный ответ из результата ask_user: понимает блок questionnaire-response и текст Q/A. */
internal fun answersFromToolResult(call: ChatToolCall): List<QuestionAnswer>? {
    val raw = call.result?.takeIf { it.isNotBlank() } ?: return null
    val text = extractResultText(raw)
    val open = text.indexOf("<questionnaire-response")
    if (open >= 0) {
        val openEnd = text.indexOf('>', open)
        if (openEnd >= 0) {
            val close = text.indexOf("</questionnaire-response", openEnd)
            val innerEnd = if (close >= 0) close else text.length
            val inner = text.substring(openEnd + 1, innerEnd)
            val after = if (close >= 0) {
                val closeEnd = text.indexOf('>', close + 2).let { if (it >= 0) it + 1 else text.length }
                text.substring(closeEnd)
            } else {
                ""
            }
            val parsed = parseQuestionnaireAnswerBlock(inner, after)
            if (parsed.entries.isNotEmpty()) return parsed.entries
        }
    }
    return parseFullQaPairs(text)
}

/** Собирает выбранные ответы из сообщений переписки: Q/A и блоки ответа. */
internal fun collectQuestionAnswers(messages: List<ru.thepirate.bunny.data.ChatMessage>): Map<String, String> {
    val result = LinkedHashMap<String, String>()
    for (message in messages) {
        if (message.role != "user") continue
        for (segment in messageSegments(message.content)) {
            if (segment !is ServiceAnswer || !segment.readable) continue
            for (entry in segment.entries) {
                if (entry.skipped || entry.answer.isBlank() || entry.question.isBlank()) continue
                result[entry.question.trim()] = entry.answer.trim()
            }
        }
    }
    return result
}

private fun parseXmlAnswers(inner: String): List<QuestionAnswer>? {
    val answersBlock = XML_ANSWERS.find(inner)?.groupValues?.get(1) ?: return null
    val entries = ArrayList<QuestionAnswer>()
    for (match in XML_ANSWER.findAll(answersBlock)) {
        val body = match.groupValues[1]
        val stepId = xmlTagText(body, "stepId")
        val selectedBlock = XML_SELECTED_OPTIONS.find(body)?.groupValues?.get(1).orEmpty()
        val items = XML_ITEM.findAll(selectedBlock).map { decodeXml(it.groupValues[1].trim()) }.filter { it.isNotEmpty() }.toList()
        val selectedOther = xmlTagText(body, "selectedOther").equals("true", ignoreCase = true)
        val otherText = decodeXml(xmlTagText(body, "otherText")).trim()
        val skipped = xmlTagText(body, "skipped").equals("true", ignoreCase = true)
        val parts = ArrayList<String>(items)
        if (selectedOther && otherText.isNotEmpty()) parts.add(otherText)
        val answer = parts.joinToString(", ")
        if (stepId.isEmpty() && answer.isEmpty()) continue
        entries.add(
            QuestionAnswer(
                question = decodeXml(stepId).trim(),
                answer = answer,
                skipped = skipped || answer.isEmpty(),
            ),
        )
    }
    return entries
}

private fun parseJsonAnswers(inner: String): List<QuestionAnswer>? {
    val trimmed = inner.trim()
    if (!trimmed.startsWith("{")) return null
    val json = try {
        JSONObject(trimmed)
    } catch (e: Exception) {
        return null
    }
    if (json.optInt("schemaVersion", 0) != 2) return null
    val answers = json.optJSONArray("answers") ?: return null
    val entries = ArrayList<QuestionAnswer>()
    for (index in 0 until answers.length()) {
        val item = answers.optJSONObject(index) ?: continue
        val question = item.optString("question").trim().ifEmpty { item.optString("stepId").trim() }
        val labels = stringArray(item.optJSONArray("selectedOptionLabels"))
        val ids = stringArray(item.optJSONArray("selectedOptionIds"))
        val parts = ArrayList<String>()
        if (ids.isNotEmpty()) {
            ids.forEachIndexed { i, id -> parts.add(labels.getOrNull(i)?.takeIf { it.isNotEmpty() } ?: id) }
        } else if (labels.isNotEmpty()) {
            parts.addAll(labels)
        }
        val otherText = item.optString("otherText").trim()
        if (item.optBoolean("selectedOther", false) && otherText.isNotEmpty()) parts.add(otherText)
        val skipped = item.optBoolean("skipped", false)
        val answer = parts.joinToString(", ")
        if (question.isEmpty() && answer.isEmpty()) continue
        entries.add(QuestionAnswer(question = question, answer = answer, skipped = skipped || answer.isEmpty()))
    }
    return entries
}

private fun stringArray(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    val out = ArrayList<String>(array.length())
    for (i in 0 until array.length()) {
        val value = array.optString(i).trim()
        if (value.isNotEmpty()) out.add(value)
    }
    return out
}

private fun xmlTagText(body: String, tag: String): String {
    val regex = Regex("(?is)<" + tag + "\\b[^>]*>([\\s\\S]*?)</" + tag + "\\s*>")
    return regex.find(body)?.groupValues?.get(1).orEmpty()
}

private fun decodeXml(value: String): String = value
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&apos;", "'")
    .replace("&#39;", "'")
    .replace("&amp;", "&")

private fun unescapeQa(value: String): String = QA_ESCAPE.replace(value) { it.groupValues[1] }

private fun extractResultText(raw: String): String {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("[") && !trimmed.startsWith("{")) return raw
    val collected = StringBuilder()
    fun collect(value: Any?) {
        when (value) {
            is String -> collected.append(value).append('\n')
            is JSONArray -> for (i in 0 until value.length()) collect(value.opt(i))
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) collect(value.opt(keys.next()))
            }
        }
    }
    try {
        if (trimmed.startsWith("[")) collect(JSONArray(trimmed)) else collect(JSONObject(trimmed))
    } catch (e: Exception) {
        return raw
    }
    val text = collected.toString()
    return if (text.contains("<questionnaire-response") || text.contains(QA_QUESTION_MARK)) text else raw
}
