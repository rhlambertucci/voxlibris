package br.com.voxlibris.data

import br.com.voxlibris.access.ActiveProviderStore
import br.com.voxlibris.access.AiProvider
import br.com.voxlibris.profile.GenerationFailure
import br.com.voxlibris.profile.GenerationInput
import br.com.voxlibris.profile.GenerationKind
import br.com.voxlibris.profile.GenerationProblem
import br.com.voxlibris.profile.ProfileGenerationProvider
import br.com.voxlibris.profile.ProfileReply
import br.com.voxlibris.recommendation.LanguageHint
import br.com.voxlibris.recommendation.RecommendationCategory
import br.com.voxlibris.recommendation.RecommendationFocus
import br.com.voxlibris.recommendation.RecommendationGenerationProvider
import br.com.voxlibris.recommendation.RecommendationInput
import br.com.voxlibris.recommendation.RecommendedTitle
import java.io.File
import java.math.BigDecimal
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class RoutingAiProvidersTest {
    @Test fun profileRouterUsesOnlyActiveProviderWithoutFallback() = runTest {
        val store = MemoryActiveProviderStore(AiProvider.CHATGPT)
        val chatGptCalls = mutableListOf<GenerationInput>()
        val geminiCalls = mutableListOf<GenerationInput>()
        var chatGptFailure: GenerationProblem? = null
        var geminiFailure: GenerationProblem? = null

        val router = RoutingProfileProvider(
            activeProvider = store,
            chatGpt = object : ProfileGenerationProvider {
                override fun estimate(input: GenerationInput): BigDecimal? = null
                override suspend fun generate(input: GenerationInput): ProfileReply {
                    chatGptCalls += input
                    chatGptFailure?.let { throw GenerationFailure(it) }
                    return ProfileReply("Resposta ChatGPT")
                }
            },
            gemini = object : ProfileGenerationProvider {
                override fun estimate(input: GenerationInput): BigDecimal? = null
                override suspend fun generate(input: GenerationInput): ProfileReply {
                    geminiCalls += input
                    geminiFailure?.let { throw GenerationFailure(it) }
                    return ProfileReply("Resposta Gemini")
                }
            },
        )

        val input = GenerationInput(GenerationKind.ANALYSIS, "Pedido", "Resumo")
        assertNull(router.estimate(input))
        assertEquals("Resposta ChatGPT", router.generate(input).message)
        assertEquals(1, chatGptCalls.size)
        assertEquals(0, geminiCalls.size)

        chatGptFailure = GenerationProblem.LIMIT
        try {
            router.generate(input)
            fail("Must not fall back to Gemini")
        } catch (failure: GenerationFailure) {
            assertEquals(GenerationProblem.LIMIT, failure.problem)
        }
        assertEquals(0, geminiCalls.size)

        store.write(AiProvider.GEMINI)
        assertEquals("Resposta Gemini", router.generate(input).message)
        assertEquals(2, chatGptCalls.size)
        assertEquals(1, geminiCalls.size)

        geminiFailure = GenerationProblem.ACCESS
        try {
            router.generate(input)
            fail("Must not fall back to ChatGPT")
        } catch (failure: GenerationFailure) {
            assertEquals(GenerationProblem.ACCESS, failure.problem)
        }
        assertEquals(2, chatGptCalls.size)
    }

    @Test fun recommendationRouterUsesOnlyActiveProviderWithoutFallback() = runTest {
        val store = MemoryActiveProviderStore(AiProvider.GEMINI)
        var chatGptCalls = 0
        var geminiCalls = 0
        var geminiFailure: GenerationProblem? = null

        val router = RoutingRecommendationProvider(
            activeProvider = store,
            chatGpt = object : RecommendationGenerationProvider {
                override fun estimate(input: RecommendationInput): BigDecimal? = null
                override suspend fun generate(input: RecommendationInput): List<RecommendedTitle> {
                    chatGptCalls++
                    return listOf(sampleTitle("Livro ChatGPT"))
                }
            },
            gemini = object : RecommendationGenerationProvider {
                override fun estimate(input: RecommendationInput): BigDecimal? = null
                override suspend fun generate(input: RecommendationInput): List<RecommendedTitle> {
                    geminiCalls++
                    geminiFailure?.let { throw GenerationFailure(it) }
                    return listOf(sampleTitle("Livro Gemini"))
                }
            },
        )

        val input = RecommendationInput("Sugira", "Poesia", "", RecommendationFocus.BALANCED)
        assertNull(router.estimate(input))
        assertEquals("Livro Gemini", router.generate(input).single().title)
        assertEquals(0, chatGptCalls)
        assertEquals(1, geminiCalls)

        geminiFailure = GenerationProblem.UNAVAILABLE
        try {
            router.generate(input)
            fail("Must not fall back to ChatGPT")
        } catch (failure: GenerationFailure) {
            assertEquals(GenerationProblem.UNAVAILABLE, failure.problem)
        }
        assertEquals(0, chatGptCalls)

        store.write(AiProvider.CHATGPT)
        assertEquals("Livro ChatGPT", router.generate(input).single().title)
        assertEquals(1, chatGptCalls)
        assertEquals(2, geminiCalls)
    }

    @Test fun fileActiveProviderStoreDefaultsToChatGptPersistsSelectionAndHandlesCorruptFile() = runTest {
        val tempDir = Files.createTempDirectory("vox-active-provider").toFile()
        try {
            val file = File(tempDir, "ai-provider/active")
            val store = FileActiveProviderStore(file)
            assertEquals(AiProvider.CHATGPT, store.read())

            store.write(AiProvider.GEMINI)
            assertEquals(AiProvider.GEMINI, FileActiveProviderStore(file).read())

            store.write(AiProvider.CHATGPT)
            assertEquals(AiProvider.CHATGPT, FileActiveProviderStore(file).read())

            file.writeText("INVALID_PROVIDER", Charsets.UTF_8)
            assertEquals(AiProvider.CHATGPT, FileActiveProviderStore(file).read())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun sampleTitle(title: String) = RecommendedTitle(
        title,
        "Autoria",
        "Sinopse breve.",
        "Justificativa.",
        RecommendationCategory.CLOSE,
        LanguageHint.PT_BR,
    )
}

private class MemoryActiveProviderStore(private var value: AiProvider) : ActiveProviderStore {
    override suspend fun read(): AiProvider = value
    override suspend fun write(provider: AiProvider) {
        value = provider
    }
}
