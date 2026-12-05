package com.flaxon.bildirim

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64

class NhlSifreTest {
    // Python (cryptography) ile aynı anahtar/IV kullanılarak üretildi; ilk blok gerçek .nhl yedeğinin ilk bloğuyla aynı.
    private val ornek = "UjUklbT2l2u5qnb7ZA6grq/VQ/bVZQoNakzihgOxXdevwRF/bOZ/1ywyYATHheNr"
    private val duz = """{"notifications":[],"notifications_size":0}"""

    @Test fun orijinalYedekBiciminiCozer() =
        assertEquals(duz, String(NhlSifre.coz(Base64.getDecoder().decode(ornek))))

    @Test fun sifreleCozTersidir() =
        assertEquals("çğışöü 🧡", String(NhlSifre.coz(NhlSifre.sifrele("çğışöü 🧡".toByteArray()))))

    @Test fun sifreleOrijinalleAyniCiktiyiVerir() =
        assertEquals(ornek, Base64.getEncoder().encodeToString(NhlSifre.sifrele(duz.toByteArray())))
}
