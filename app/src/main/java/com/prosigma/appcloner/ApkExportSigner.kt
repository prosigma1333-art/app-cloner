package com.prosigma.appcloner

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.android.apksig.ApkSigner
import com.android.apksig.ApkVerifier
import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Calendar
import java.util.UUID
import javax.security.auth.x500.X500Principal

object ApkExportSigner {
    private const val KEY_ALIAS = "app-cloner-local-signing-key"

    fun signAndVerify(context: Context, input: File): File {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias(KEY_ALIAS)) {
            val from = Calendar.getInstance()
            val until = Calendar.getInstance().apply { add(Calendar.YEAR, 25) }
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            )
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setCertificateSubject(X500Principal("CN=App Cloner Local Key"))
                .setCertificateSerialNumber(BigInteger.valueOf(System.currentTimeMillis()))
                .setCertificateNotBefore(from.time)
                .setCertificateNotAfter(until.time)
                .build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply {
                initialize(spec)
                generateKeyPair()
            }
        }

        val key = store.getKey(KEY_ALIAS, null) as? PrivateKey
            ?: error("Could not access the local signing key.")
        val cert = store.getCertificate(KEY_ALIAS) as? X509Certificate
            ?: error("Could not load the signing certificate.")
        val signer = ApkSigner.SignerConfig.Builder("App Cloner", key, listOf(cert)).build()
        val output = context.cacheDir.resolve("signed-${UUID.randomUUID()}.apk")
        try {
            ApkSigner.Builder(listOf(signer))
                .setInputApk(input)
                .setOutputApk(output)
                .setV1SigningEnabled(true)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(true)
                .build()
                .sign()
            check(ApkVerifier.Builder(output).build().verify().isVerified) {
                "The generated APK signature failed verification."
            }
            return output
        } catch (e: Exception) {
            output.delete()
            throw e
        }
    }
}
