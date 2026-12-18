package app.pixelmark.hylo.core.security

import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class PkceChallenge(
    val codeVerifier: String,
    val codeChallenge: String,
    val state: String,
    val codeChallengeMethod: String = METHOD_S256,
) {
    override fun toString(): String =
        "PkceChallenge(codeVerifier=[REDACTED], codeChallenge=$codeChallenge, state=$state, codeChallengeMethod=$codeChallengeMethod)"

    companion object {
        const val METHOD_S256: String = "S256"
    }
}

object PkceChallengeGenerator {
    private const val RANDOM_BYTES_LENGTH = 32
    private val defaultSecureRandom = SecureRandom()

    fun generate(secureRandom: SecureRandom = defaultSecureRandom): PkceChallenge {
        val verifierBytes = ByteArray(RANDOM_BYTES_LENGTH).also(secureRandom::nextBytes)
        val stateBytes = ByteArray(RANDOM_BYTES_LENGTH).also(secureRandom::nextBytes)
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val verifier = encoder.encodeToString(verifierBytes)
        val state = encoder.encodeToString(stateBytes)
        val challenge = computeS256Challenge(verifier)
        return PkceChallenge(
            codeVerifier = verifier,
            codeChallenge = challenge,
            state = state,
            codeChallengeMethod = PkceChallenge.METHOD_S256,
        )
    }

    fun computeS256Challenge(codeVerifier: String): String {
        require(codeVerifier.isNotBlank()) { "PKCE code_verifier must not be blank" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun buildNativeAuthorizeUrl(
        baseUrl: String,
        provider: String,
        redirectUri: String,
        challenge: PkceChallenge,
    ): String {
        val normalizedBase = baseUrl.trim().trimEnd('/')
        val query = buildList {
            if (provider.isNotBlank()) {
                add("provider=${urlEncode(provider)}")
            }
            add("code_challenge=${urlEncode(challenge.codeChallenge)}")
            add("code_challenge_method=${urlEncode(challenge.codeChallengeMethod)}")
            add("redirect_uri=${urlEncode(redirectUri)}")
            add("state=${urlEncode(challenge.state)}")
        }.joinToString("&")
        return "$normalizedBase/auth/native/authorize?$query"
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, "UTF-8")
}
