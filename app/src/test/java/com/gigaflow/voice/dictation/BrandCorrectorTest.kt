package com.gigaflow.voice.dictation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BrandCorrectorTest {

    @Test
    fun `single-word brand is restored`() {
        assertEquals("Скачай Telegram", BrandCorrector.correct("Скачай телеграм"))
    }

    @Test
    fun `brand written in two alphabets is restored`() {
        assertEquals("Напиши в Telegram.", BrandCorrector.correct("Напиши в Teleграм."))
        assertEquals("Открой GitHub", BrandCorrector.correct("Открой GitHаб"))
        assertEquals("USB-кабель и IT-отдел, smartфон", BrandCorrector.correct("USB-кабель и IT-отдел, smartфон"))
    }

    @Test
    fun `spaced rendering is joined into the brand`() {
        assertEquals("Я запушил на GitHub", BrandCorrector.correct("Я запушил на гит хаб"))
    }

    @Test
    fun `multi-word phrase wins over its prefix`() {
        assertEquals("Открой Google Chrome", BrandCorrector.correct("Открой гугл хром"))
    }

    @Test
    fun `bare prefix still maps to the short brand`() {
        assertEquals("Поиск в Google", BrandCorrector.correct("Поиск в гугл"))
    }

    @Test
    fun `matching is case-insensitive`() {
        assertEquals("GitHub упал", BrandCorrector.correct("Гит Хаб упал"))
    }

    @Test
    fun `punctuation around the match is preserved`() {
        assertEquals("Зайди на GitHub.", BrandCorrector.correct("Зайди на гитхаб."))
    }

    @Test
    fun `inflected forms are left untouched (word boundary)`() {
        // "гугле" is a declined form, not the bare brand — must not become "Google".
        assertEquals("искал в гугле", BrandCorrector.correct("искал в гугле"))
    }

    @Test
    fun `does not corrupt ordinary words that merely contain a brand substring`() {
        assertEquals("телеграмма пришла", BrandCorrector.correct("телеграмма пришла"))
    }

    @Test
    fun `already-latin text is unchanged`() {
        assertEquals("Push to GitHub now", BrandCorrector.correct("Push to GitHub now"))
    }

    @Test
    fun `multiple brands in one sentence`() {
        assertEquals(
            "Wi-Fi и YouTube тормозят",
            BrandCorrector.correct("вай фай и ютуб тормозят"),
        )
    }

    @Test
    fun `text without brands is returned as-is`() {
        val s = "Просто обычное предложение без брендов."
        assertEquals(s, BrandCorrector.correct(s))
    }

    @Test
    fun `empty input`() {
        assertEquals("", BrandCorrector.correct(""))
    }
}
