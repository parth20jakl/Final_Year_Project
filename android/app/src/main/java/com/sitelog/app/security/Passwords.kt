package com.sitelog.app.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Passwords are never stored: the Excel file keeps a salted PBKDF2 hash. */
object Passwords {
    private const val ITERATIONS = 120_000
    private const val BITS = 256
    const val MIN_LENGTH = 6

    data class Hashed(val hash: String, val salt: String)

    fun hash(password: String): Hashed {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return Hashed(derive(password, salt).toHex(), salt.toHex())
    }

    fun matches(password: String, hash: String, salt: String): Boolean {
        val saltBytes = salt.fromHex() ?: return false
        val expected = hash.fromHex() ?: return false
        return MessageDigest.isEqual(derive(password, saltBytes), expected)
    }

    private fun derive(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

    private fun String.fromHex(): ByteArray? {
        if (isEmpty() || length % 2 != 0) return null
        return runCatching { ByteArray(length / 2) { substring(it * 2, it * 2 + 2).toInt(16).toByte() } }.getOrNull()
    }
}
