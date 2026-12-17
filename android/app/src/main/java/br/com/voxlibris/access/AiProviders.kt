package br.com.voxlibris.access

enum class AiProvider { CHATGPT, GEMINI }

enum class GeminiModel(val id: String, val label: String, val tierHint: String) {
    HYDROGEN("gemini-4-hydrogen", "Gemini 4 Hydrogen", "Padrão · Free Tier e créditos Pro/Ultra"),
    NEON("gemini-4-neon", "Gemini 4 Neon", "Créditos Pro/Ultra (Paid Tier)"),
    CARBON("gemini-4-carbon", "Gemini 4 Carbon", "Créditos Pro/Ultra (Paid Tier)"),
    FLASH_38("gemini-3.8-flash", "Gemini 3.8 Flash", "Rápido · Free Tier e créditos Pro/Ultra"),
    ;

    companion object {
        val DEFAULT = HYDROGEN
        fun fromId(id: String?): GeminiModel = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

interface ActiveProviderStore {
    suspend fun read(): AiProvider
    suspend fun write(provider: AiProvider)
}

data class ActiveDestination(val provider: AiProvider, val modelLabel: String) {
    val label: String
        get() = when (provider) {
            AiProvider.CHATGPT -> "OpenAI via seu acesso SIWC · $modelLabel"
            AiProvider.GEMINI -> "Google Gemini API (AI Studio) · $modelLabel"
        }

    companion object {
        val CHATGPT_DEFAULT = ActiveDestination(AiProvider.CHATGPT, "GPT-6-Luna")
        fun gemini(model: GeminiModel) = ActiveDestination(AiProvider.GEMINI, model.label)
    }
}
