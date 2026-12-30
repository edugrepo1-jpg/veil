package dev.veil.launcher.voice

import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceAnswersTest {
    @Test fun `answers the greeting the phone transcribed`() {
        assertEquals(
            "Olá! Posso abrir um app, sintonizar um canal ou pesquisar algo para você.",
            VoiceAnswers.localAnswer("ola tudo bem"),
        )
    }

    @Test fun `uses the local clock`() {
        val time = ZonedDateTime.parse("2026-12-30T20:55:00-03:00")
        assertEquals("Agora são 20:55.", VoiceAnswers.localAnswer("que horas sao", time))
        assertEquals("Agora são 20:55.", VoiceAnswers.localAnswer("quantas horas sao", time))
        assertNull(VoiceAnswers.localAnswer("por que o ceu e azul", time))
    }

    @Test fun `only explicit search requests open Google automatically`() {
        assertEquals("Parnamirim Pernambuco", VoiceAnswers.searchQuery("Pesquise no Google por Parnamirim Pernambuco"))
        assertEquals("fotos do Recife", VoiceAnswers.searchQuery("Busque fotos do Recife"))
        assertNull(VoiceAnswers.searchQuery("Por que o céu é azul?"))
    }
}
