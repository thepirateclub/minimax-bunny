package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatToolCall
import java.io.File

class ServiceTagsParseTest {
    private fun textPart(content: String): MessageSegment.TextPart =
        messageSegments(content).filterIsInstance<MessageSegment.TextPart>().first()

    @Test
    fun questionnaireResponseWithQaPairsBecomesAnswerPlate() {
        val content = """
            <questionnaire-response>
              <requestId>ask_d8570edd63db25fd89eded64</requestId>
              <schemaVersion>2</schemaVersion>
              <submittedAt>1795518223302</submittedAt>
              <mode>questionnaire</mode>
              <answers>
              <answer>
                <stepId>approve</stepId>
                <selectedOther>true</selectedOther>
                <otherText>Ссылка открывается и осуществляется редирект</otherText>
              </answer>
              </answers>
            </questionnaire-response>

            Q: Открой https://chat.qwen.ai/device?user\_code=RZTG-LPKS и подтверди доступ. Что произошло?  
            A: Others: Ссылка открывается и осуществляется редирект
        """.trimIndent()
        val segments = messageSegments(content)
        assertEquals(1, segments.size)
        val answer = segments.single() as ServiceAnswer
        assertTrue(answer.readable)
        assertEquals(1, answer.entries.size)
        assertEquals(
            "Открой https://chat.qwen.ai/device?user_code=RZTG-LPKS и подтверди доступ. Что произошло?",
            answer.entries[0].question,
        )
        assertEquals("Others: Ссылка открывается и осуществляется редирект", answer.entries[0].answer)
        val display = displayMessageText(content)
        assertEquals("", display)
        assertFalse(display.contains("questionnaire-response"))
        assertFalse(display.contains("Q: "))
        assertTrue(hasVisibleMessageContent(content))
    }

    @Test
    fun unreadableQuestionnaireResponseBecomesCollapsedPlateWithoutContent() {
        val content = "<questionnaire-response><requestId>ask_broken</requestId></questionnaire-response>"
        val segments = messageSegments(content)
        val answer = segments.single() as ServiceAnswer
        assertFalse(answer.readable)
        assertTrue(answer.entries.isEmpty())
        assertEquals("", displayMessageText(content))
        assertFalse(displayMessageText(content).contains("ask_broken"))
        assertTrue(hasVisibleMessageContent(content))
    }

    @Test
    fun questionnaireResponseWithSelectedOptionsOnlyIsReadable() {
        val content = """
            <questionnaire-response>
              <answers><answer><stepId>q1_329b92ae</stepId>
              <selectedOptions><item>q1_329b92ae_opt1</item></selectedOptions>
              </answer></answers>
            </questionnaire-response>
        """.trimIndent()
        val answer = messageSegments(content).single() as ServiceAnswer
        assertTrue(answer.readable)
        assertEquals("q1_329b92ae", answer.entries.single().question)
        assertEquals("q1_329b92ae_opt1", answer.entries.single().answer)
    }

    @Test
    fun questionnaireResponseJsonVariantIsParsed() {
        val json = """{"schemaVersion":2,"answers":[{"question":"Что делать?","stepId":"s1","selectedOptionIds":["o1","o2"],"selectedOptionLabels":["Первый","Второй"],"selectedOther":true,"otherText":"Своё"}]}"""
        val content = "<questionnaire-response>" + json + "</questionnaire-response>"
        val answer = messageSegments(content).single() as ServiceAnswer
        assertTrue(answer.readable)
        assertEquals("Что делать?", answer.entries.single().question)
        assertEquals("Первый, Второй, Своё", answer.entries.single().answer)
    }

    @Test
    fun userProvidedContextAndTypoBecomeQuoteWithText() {
        val normal = "Перед\n<user-provided-context>\n# Added chat context\n\nПользователь выделил абзац\n</user-provided-context>\nПосле"
        val segments = messageSegments(normal)
        assertEquals(3, segments.size)
        assertEquals("Перед", (segments[0] as MessageSegment.TextPart).text)
        val quote = segments[1] as ServiceQuote
        assertTrue(quote.text.contains("Пользователь выделил абзац"))
        assertTrue(quote.text.contains("Added chat context"))
        assertEquals("После", (segments[2] as MessageSegment.TextPart).text)
        assertEquals("Перед\nПосле", displayMessageText(normal))
        assertFalse(displayMessageText(normal).contains("user-provided-context"))

        val typo = "<user-provider-context>Тот же смысл</user-provider-context>\nВопрос"
        val typoSegments = messageSegments(typo)
        assertEquals(2, typoSegments.size)
        assertEquals("Тот же смысл", (typoSegments[0] as ServiceQuote).text)
        assertEquals("Вопрос", (typoSegments[1] as MessageSegment.TextPart).text)
    }

    @Test
    fun unclosedAndEmptyQuoteDoNotBreakLayout() {
        val unclosed = "Ответ на <user-provided-context>\nвыделенный текст до конца"
        val segments = messageSegments(unclosed)
        assertEquals(2, segments.size)
        assertEquals("Ответ на", (segments[0] as MessageSegment.TextPart).text)
        assertEquals("выделенный текст до конца", (segments[1] as ServiceQuote).text)

        val empty = "До <user-provided-context></user-provided-context> после"
        val emptySegments = messageSegments(empty)
        assertEquals(2, emptySegments.size)
        assertTrue(emptySegments.none { it is ServiceQuote })
        assertEquals("До\nпосле", displayMessageText(empty))
    }

    @Test
    fun knownServiceBlocksBecomeCollapsedNoticesWithRealBodies() {
        val content = """
            Перед
            <task-attention task_session_id="mvs_1" wait_kind="answer">
              Задача ждёт ответа
            </task-attention>
            <system-reminder>
              <agent-context>assistant: MiniMax Code</agent-context>
              <memory-v2-summary>память</memory-v2-summary>
            </system-reminder>
            <background-task-finished>
            Local background tasks have finished.
              <task task_id="bg_1" status="succeeded" ended_at_ms="12"/>
            </background-task-finished>
            После
        """.trimIndent()
        val segments = messageSegments(content)
        val notices = segments.filterIsInstance<ServiceNotice>()
        assertEquals(3, notices.size)
        assertEquals(ServiceNoticeKind.TASK_ATTENTION, notices[0].kind)
        assertTrue(notices[0].body.contains("Задача ждёт ответа"))
        assertEquals(ServiceNoticeKind.SYSTEM_REMINDER, notices[1].kind)
        assertTrue(notices[1].body.contains("<agent-context>"))
        assertEquals(ServiceNoticeKind.BACKGROUND_TASK_FINISHED, notices[2].kind)
        assertTrue(notices[2].body.contains("Local background tasks have finished"))
        assertEquals("Перед\nПосле", displayMessageText(content))
        val display = displayMessageText(content)
        assertFalse(display.contains("<task-attention"))
        assertFalse(display.contains("</system-reminder>"))
        assertFalse(display.contains("<agent-context>"))
    }

    @Test
    fun unknownServiceTagBecomesNoticeAndOrdinaryTagsStay() {
        val unknown = "Начало\n<какой-то-тег>\n  содержимое с отступом\n</какой-то-тег>\nКонец"
        val segments = messageSegments(unknown)
        assertEquals(3, segments.size)
        assertEquals("Начало", (segments[0] as MessageSegment.TextPart).text)
        val notice = segments[1] as ServiceNotice
        assertEquals(ServiceNoticeKind.OTHER, notice.kind)
        assertEquals("какой-то-тег", notice.tagName)
        assertTrue(notice.body.contains("содержимое с отступом"))
        assertEquals("Конец", (segments[2] as MessageSegment.TextPart).text)
        assertFalse(displayMessageText(unknown).contains("какой-то-тег"))

        val ordinary = "Жирный **текст**, тег <b>жирный</b>, <3 и a < b"
        val ordinarySegments = messageSegments(ordinary)
        assertEquals(1, ordinarySegments.size)
        val part = ordinarySegments.single() as MessageSegment.TextPart
        assertEquals("Жирный текст, тег <b>жирный</b>, <3 и a < b", part.text)
        assertTrue(messageSegments("<mystery-block>скрыто</mystery-block>").single() is ServiceNotice)
    }

    @Test
    fun unclosedServiceTagAndStreamingTailNeverShowRawMarkup() {
        val unclosed = "Текст\n<system-reminder>\nнезакрытая заметка"
        val segments = messageSegments(unclosed)
        assertEquals(2, segments.size)
        assertEquals("Текст", (segments[0] as MessageSegment.TextPart).text)
        val notice = segments[1] as ServiceNotice
        assertEquals(ServiceNoticeKind.SYSTEM_REMINDER, notice.kind)
        assertEquals("незакрытая заметка", notice.body.trim())
        assertFalse(displayMessageText(unclosed).contains("<system-reminder>"))

        val partial = displayMessageText("Текст <user-provi")
        assertEquals("Текст", partial)
        assertFalse(partial.contains("<"))
        assertEquals("", displayMessageText("<questionnaire-response>"))
        assertTrue(messageSegments("<questionnaire-response>").single() is ServiceAnswer)
    }

    @Test
    fun inlineCodeKeepsServiceTagsLiteral() {
        val content = "Пример: \u0060<system-reminder>hi</system-reminder>\u0060 конец"
        val segments = messageSegments(content)
        assertEquals(1, segments.size)
        val part = segments.single() as MessageSegment.TextPart
        assertEquals("Пример: <system-reminder>hi</system-reminder> конец", part.text)
        assertTrue(part.codeSpans.isNotEmpty())
        val span = part.codeSpans.single()
        assertEquals("<system-reminder>hi</system-reminder>", part.text.substring(span.start, span.end))
    }

    @Test
    fun existingInlineCodeLinksBoldAndDeliverCardsKeepWorkingNearServiceTags() {
        val sessionId = "mvs_0123456789abcdef0123456789abcdef"
        val content = "**Готово** \u0060npm ci\u0060 ссылка [задача](#bunny/task/$sessionId) " +
            "<system-reminder>шум</system-reminder>\n" +
            "<deliver-assets><media role=\"deliverable\" type=\"file\" src=\"/tmp/a.txt\" name=\"a.txt\" caption=\"Файл\" /></deliver-assets>"
        val segments = messageSegments(content)
        assertEquals(3, segments.size)
        val text = segments[0] as MessageSegment.TextPart
        assertTrue(text.text.contains("Готово npm ci ссылка задача"))
        assertEquals(1, text.codeSpans.size)
        assertEquals(1, text.chatLinkSpans.size)
        assertEquals(sessionId, text.chatLinkSpans.single().sessionId)
        assertTrue(segments[1] is ServiceNotice)
        val item = (segments[2] as MessageSegment.Assets).items.single()
        assertEquals("a.txt", item.name)
        assertEquals("Файл", item.caption)
    }

    @Test
    fun standaloneQaTextBecomesAnswerAndFeedsChatAnswers() {
        val sent = "Q: Что делать с файлами?\nA: Удалить мусор"
        val segments = messageSegments(sent)
        val answer = segments.single() as ServiceAnswer
        assertTrue(answer.readable)
        assertEquals("Что делать с файлами?", answer.entries.single().question)
        assertEquals("Удалить мусор", answer.entries.single().answer)
        assertEquals("", displayMessageText(sent))
        val messages = listOf(ChatMessage(id = "u1", role = "user", content = sent))
        val answers = collectQuestionAnswers(messages)
        assertEquals("Удалить мусор", answers["Что делать с файлами?"])
    }

    @Test
    fun askUserPromptParsesRealQuestionnaireFields() {
        val args = """
            {"mode":"questionnaire","async":false,"title":"Qwen subscription: подтверждение входа","steps":[
              {"id":"approve","header":"Подтверждение входа",
               "question":"Открой ссылку и подтверди доступ. Что произошло?",
               "description":"Код живёт 10 минут.",
               "options":[
                 {"label":"Подтвердил, всё ок","recommended":true,"description":"Токен сохранён"},
                 {"label":"Ссылка не открывается","description":"Выдам новый device-код"},
                 {"label":"Отмена"}]}
            ]}
        """.trimIndent()
        val call = ChatToolCall(id = "tc1", name = "ask_user", status = "done", args = args)
        val prompt = parseAskUserPrompt(call)
        assertNotNull(prompt)
        assertEquals("Qwen subscription: подтверждение входа", prompt!!.title)
        val step = prompt.steps.single()
        assertEquals("approve", step.id)
        assertEquals("Подтверждение входа", step.header)
        assertEquals("Открой ссылку и подтверди доступ. Что произошло?", step.question)
        assertEquals("Код живёт 10 минут.", step.description)
        assertEquals(3, step.options.size)
        assertEquals("Подтвердил, всё ок", step.options[0].label)
        assertTrue(step.options[0].recommended)
        assertEquals("Токен сохранён", step.options[0].description)
        assertFalse(step.options[2].recommended)
        assertEquals(
            "Q: Открой ссылку и подтверди доступ. Что произошло?\nA: Подтвердил, всё ок",
            questionAnswerText(step, step.options[0]),
        )
    }

    @Test
    fun askUserPromptRejectsWrongToolMalformedArgsAndQuestionsWithoutOptions() {
        assertNull(parseAskUserPrompt(ChatToolCall("1", "read", "done", "{}")))
        assertNull(parseAskUserPrompt(ChatToolCall("2", "ask_user", "running", "{\"steps\":[")))
        assertNull(parseAskUserPrompt(ChatToolCall("3", "ask_user", "done", "{\"steps\":[{\"question\":\"Q?\"}]}")))
        assertNull(parseAskUserPrompt(ChatToolCall("4", "ask_user", "done", "{\"steps\":[{\"question\":\"Q?\",\"options\":[]}]}")))
        assertNull(parseAskUserPrompt(ChatToolCall("5", "ask_user", "done", "")))
    }

    @Test
    fun askUserResultWithQuestionnaireResponseShowsGivenAnswer() {
        val result = """
            <questionnaire-response>
              <requestId>ask_6ec09797d9050320ae0cf1b5</requestId>
              <schemaVersion>2</schemaVersion>
              <submittedAt>1795518330355</submittedAt>
              <mode>questionnaire</mode>
              <answers>
              <answer>
                <stepId>approve2</stepId>
                <selectedOptions><item>approve2_opt1</item></selectedOptions>
              </answer>
              </answers>
            </questionnaire-response>

            Q: Что на странице?  
            A: Подтвердил, токен получен
        """.trimIndent()
        val call = ChatToolCall(id = "tc2", name = "ask_user", status = "done", args = "{}", result = result)
        val answers = answersFromToolResult(call)
        assertNotNull(answers)
        assertEquals("Что на странице?", answers!!.single().question)
        assertEquals("Подтвердил, токен получен", answers.single().answer)
    }

    @Test
    fun bareNestedTagsAreStrippedOnlyInsideServiceBody() {
        val body = "Итог</task>\n<task task_id=\"bg_1\"/>\nпример `code <task x=\"1\"/>`"
        val cleaned = stripBareServiceTags(body)
        assertTrue(cleaned.contains("Итог"))
        assertFalse(cleaned.contains("task_id"))
        assertFalse(cleaned.contains("</task>"))
        assertTrue(cleaned.contains("code <task x=\"1\"/>"))
        assertEquals("a < b и <3", stripBareServiceTags("a < b и <3"))
    }

    @Test
    fun newStringsExistInBothLocales() {
        val module = listOf(File("."), File("app"))
            .firstOrNull { File(it, "src/main/res/values/strings.xml").isFile }
            ?: error("module directory not found")
        val en = File(module, "src/main/res/values/strings.xml").readText()
        val ru = File(module, "src/main/res/values-ru/strings.xml").readText()
        listOf(
            "question_default_title",
            "question_recommended",
            "question_answer_sent",
            "answer_plate_label",
            "answer_plate_unreadable",
            "answer_no_answer",
            "quote_label",
            "service_notice_system_reminder",
            "service_notice_task_attention",
            "service_notice_background_task",
            "service_notice_unknown",
        ).forEach { name ->
            assertTrue(name + " must exist in English", en.contains("name=\"" + name + "\""))
            assertTrue(name + " must exist in Russian", ru.contains("name=\"" + name + "\""))
        }
    }
}
