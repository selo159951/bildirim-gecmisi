package com.flaxon.bildirim

import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * "Notification History Log" (com.ikvaesolutions) .nhl yedek şifrelemesi.
 * Orijinal uygulamadan çözümlendi: AES-128-CBC/PKCS5, anahtar = PBKDF2-HMAC-SHA1(
 * "secret1234567890", tuz "0000111100001111", 1000 tur), IV = "abcdefghijklmnop".
 * Aynı biçimi yazdığımız için iki uygulama birbirinin yedeğini açabilir.
 */
object NhlSifre {
    private val anahtar: SecretKeySpec by lazy {
        // Orijinali "PBKDF2WithHmacSHA1And8bit" kullanır; ASCII parolada sonuç aynıdır.
        val spec = PBEKeySpec("secret1234567890".toCharArray(), "0000111100001111".toByteArray(), 1000, 128)
        SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded, "AES")
    }
    private val ivSpec = IvParameterSpec("abcdefghijklmnop".toByteArray())

    fun sifreci(mod: Int): Cipher = Cipher.getInstance("AES/CBC/PKCS5Padding").apply { init(mod, anahtar, ivSpec) }

    private fun calistir(mod: Int, veri: ByteArray): ByteArray = sifreci(mod).doFinal(veri)

    fun coz(veri: ByteArray): ByteArray = calistir(Cipher.DECRYPT_MODE, veri)
    fun sifrele(veri: ByteArray): ByteArray = calistir(Cipher.ENCRYPT_MODE, veri)
}
