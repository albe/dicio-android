package org.stypox.dicio.skills.timer

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.dicio.numbers.ParserFormatter
import org.dicio.skill.standard.util.MatchHelper
import org.stypox.dicio.sentences.Sentences
import org.stypox.dicio.sentences.Sentences.Timer
import java.time.Duration
import java.util.Locale

class GermanTimerSentencesTest : StringSpec({
    val data = Sentences.Timer["de"].shouldNotBeNull()
    val parserFormatter = ParserFormatter(Locale.GERMAN)

    fun match(input: String): Timer {
        val (score, result) = data.score(MatchHelper(parserFormatter, input), input)
        withClue("score of \"$input\", matched as $result") {
            score.scoreIn01Range() shouldBeGreaterThan 0.85f
        }
        return result
    }

    mapOf(
        "timer fünf minuten" to Duration.ofMinutes(5),
        "timer auf zehn minuten" to Duration.ofMinutes(10),
        "stelle einen timer auf fünf minuten" to Duration.ofMinutes(5),
        "stell den timer auf eine stunde" to Duration.ofHours(1),
        "starte einen timer für dreißig sekunden" to Duration.ofSeconds(30),
        "mach einen timer für fünfundzwanzig minuten an" to Duration.ofMinutes(25),
        "stell einen fünf minuten timer" to Duration.ofMinutes(5),
        "einen timer auf fünf minuten stellen" to Duration.ofMinutes(5),
        "erinnere mich in zwei stunden" to Duration.ofHours(2),
        "stell einen timer" to null,
        "timer stellen" to null,
    ).forEach { (input, duration) ->
        "set: $input" {
            match(input).shouldBeInstanceOf<Timer.Set>()
                .duration?.toJavaDuration() shouldBe duration
        }
    }

    listOf(
        "timer abbrechen", "timer stoppen", "timer stopp", "timer aus", "den timer beenden",
        "alle timer löschen", "stoppe den timer", "stopp den timer", "halte den timer an",
        "brich den timer ab", "stell den timer aus", "mach den timer aus", "schalte den timer ab",
        "beende den timer", "stoppe den timer bitte", "alarm aus", "stopp den alarm", "mach den alarm aus",
    ).forEach { input ->
        "cancel: $input" {
            match(input).shouldBeInstanceOf<Timer.Cancel>().name shouldBe null
        }
    }

    listOf(
        "wie lange läuft der timer noch", "wie lange geht der timer noch", "wie lange noch",
        "wie viel zeit ist noch auf dem timer", "wie viel zeit hat der timer noch",
        "wann läuft der timer ab", "wann ist der timer fertig", "wann klingelt der timer",
    ).forEach { input ->
        "query: $input" {
            match(input).shouldBeInstanceOf<Timer.Query>().name shouldBe null
        }
    }

    "timer names are captured" {
        match("stoppe den timer namens nudeln").shouldBeInstanceOf<Timer.Cancel>()
            .name?.trim() shouldBe "nudeln"
    }
})
