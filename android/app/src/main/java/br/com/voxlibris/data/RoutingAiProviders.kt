package br.com.voxlibris.data

import br.com.voxlibris.access.ActiveProviderStore
import br.com.voxlibris.access.AiProvider
import br.com.voxlibris.profile.GenerationInput
import br.com.voxlibris.profile.ProfileGenerationProvider
import br.com.voxlibris.profile.ProfileReply
import br.com.voxlibris.recommendation.RecommendationGenerationProvider
import br.com.voxlibris.recommendation.RecommendationInput
import br.com.voxlibris.recommendation.RecommendedTitle
import java.math.BigDecimal

/** Routes generation strictly to the active provider without cross-provider fallback. */
class RoutingProfileProvider(
    private val activeProvider: ActiveProviderStore,
    private val chatGpt: ProfileGenerationProvider,
    private val gemini: ProfileGenerationProvider,
) : ProfileGenerationProvider {
    override fun estimate(input: GenerationInput): BigDecimal? = null

    override suspend fun generate(input: GenerationInput): ProfileReply =
        when (activeProvider.read()) {
            AiProvider.CHATGPT -> chatGpt.generate(input)
            AiProvider.GEMINI -> gemini.generate(input)
        }
}

/** Routes recommendation requests strictly to the active provider without cross-provider fallback. */
class RoutingRecommendationProvider(
    private val activeProvider: ActiveProviderStore,
    private val chatGpt: RecommendationGenerationProvider,
    private val gemini: RecommendationGenerationProvider,
) : RecommendationGenerationProvider {
    override fun estimate(input: RecommendationInput): BigDecimal? = null

    override suspend fun generate(input: RecommendationInput): List<RecommendedTitle> =
        when (activeProvider.read()) {
            AiProvider.CHATGPT -> chatGpt.generate(input)
            AiProvider.GEMINI -> gemini.generate(input)
        }
}
