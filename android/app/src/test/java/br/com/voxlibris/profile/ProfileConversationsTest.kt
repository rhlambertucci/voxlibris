package br.com.voxlibris.profile

import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ProfileConversationsTest {
    @Test fun unsafeCostValuesAndInvalidProviderOutputCannotReplaceThePreviousState() = runTest {
        val provider = ControlledProfileProvider()
        val conversations = ProfileConversations(MemoryConversationStore(), provider)
        assertEquals(GenerationResult.Invalid, conversations.configureCostLimit(BigDecimal("1E+1000000")))
        val before = conversations.current()
        provider.reply = ProfileReply("", listOf(SuggestedInterpretation(ProfileField.THEMES, "Proposta inválida")))
        val preview = conversations.prepare(GenerationKind.ANALYSIS, "Analisar", "")!!
        assertEquals(GenerationResult.Failed, conversations.send(preview.id, true))
        assertEquals(GenerationProblem.INVALID_RESPONSE, conversations.lastProblem)
        assertEquals(before, conversations.current())
    }

    @Test fun skippingAQuestionIsLocalAndPersistsUntilTheReaderChoosesAnotherRequest() = runTest {
        val provider = ControlledProfileProvider()
        val conversations = ProfileConversations(MemoryConversationStore(), provider)
        val id = conversations.start("Perguntas opcionais")!!
        val preview = conversations.prepare(GenerationKind.CONVERSATION, "Converse comigo", "", id)!!
        conversations.send(preview.id, true)
        assertEquals(GenerationResult.Saved, conversations.skipQuestion(id))
        assertTrue(conversations.current().conversations.single().turns.last().skipped)
        assertEquals(1, provider.requests.size)
    }

    @Test fun aPreviewCannotOutliveAChangedCostPolicyOrAPausedConversation() = runTest {
        val store = MemoryConversationStore()
        val provider = ControlledProfileProvider()
        val gate = GenerationPolicy()
        val conversations = ProfileConversations(store, provider, gate)
        val other = ProfileConversations(store, provider, gate)
        val id = conversations.start("Prévia")!!
        var preview = conversations.prepare(GenerationKind.CONVERSATION, "Pedido", "", id)!!
        other.configureCostLimit(BigDecimal("0.01"))
        assertEquals(GenerationResult.PreviewRequired, conversations.send(preview.id, true))
        preview = conversations.prepare(GenerationKind.CONVERSATION, "Pedido", "", id)!!
        other.pause(id, true)
        assertEquals(GenerationResult.PreviewRequired, conversations.send(preview.id, true))
        assertTrue(provider.requests.isEmpty())
    }

    @Test fun refusedInterpretationsStayRefusedAndNewAnalysisShowsChangesWithoutReproposingAcceptedText() = runTest {
        val provider = ControlledProfileProvider()
        val store = MemoryConversationStore()
        var conversations = ProfileConversations(store, provider)
        provider.reply = ProfileReply("Primeira", listOf(SuggestedInterpretation(ProfileField.THEMES, "Memória")))
        var preview = conversations.prepare(GenerationKind.ANALYSIS, "Analise", "")!!
        assertEquals(GenerationResult.Saved, conversations.send(preview.id, true))
        conversations.review(conversations.current().profile.inferences.single().id, InferenceState.REFUSED)
        conversations = ProfileConversations(store, provider) // refusal is persistent state, not an in-memory filter
        provider.reply = ProfileReply("Segunda", listOf(SuggestedInterpretation(ProfileField.THEMES, "  MEMÓRIA. "),
            SuggestedInterpretation(ProfileField.INTERESTS, "Memória"),
            SuggestedInterpretation(ProfileField.INTERESTS, "Viagens")))
        preview = conversations.prepare(GenerationKind.ANALYSIS, "Nova análise", "")!!
        assertEquals(GenerationResult.Saved, conversations.send(preview.id, true))
        val second = conversations.current().analyses.last()
        assertEquals(listOf(SuggestedInterpretation(ProfileField.INTERESTS, "Viagens")), second.added)
        assertEquals(listOf(SuggestedInterpretation(ProfileField.THEMES, "Memória")), second.removed)
        val travel = conversations.current().profile.inferences.single { it.state == InferenceState.PROPOSED }
        conversations.review(travel.id, InferenceState.ACCEPTED, "Viagens lentas")
        preview = conversations.prepare(GenerationKind.ANALYSIS, "Analise de novo", "")!!
        assertEquals(GenerationResult.Saved, conversations.send(preview.id, true))
        assertTrue(conversations.current().analyses.last().added.isEmpty())
        assertEquals(2, conversations.current().profile.inferences.size)
        assertEquals(DeclaredPreferences("Viagens lentas"), conversations.current().profile.effective())
    }

    @Test fun interpretationsNeedReviewAndCorrectionsKeepTheirOriginWhileDeclarationsWin() = runTest {
        val provider = ControlledProfileProvider()
        provider.reply = ProfileReply("Análise inicial", listOf(
            SuggestedInterpretation(ProfileField.INTERESTS, "Terror"),
            SuggestedInterpretation(ProfileField.THEMES, "Memória"),
            SuggestedInterpretation(ProfileField.REFERENCES, "Autor sugerido")))
        val store = MemoryConversationStore(ReaderProfile(DeclaredPreferences("Poesia")))
        val conversations = ProfileConversations(store, provider)
        val preview = conversations.prepare(GenerationKind.ANALYSIS, "Analise este resumo", "Resumo revisado")!!
        assertEquals(GenerationResult.Saved, conversations.send(preview.id, true))
        val proposed = conversations.current().profile
        assertEquals(DeclaredPreferences("Poesia"), proposed.effective())
        assertTrue(proposed.inferences.all { it.state == InferenceState.PROPOSED })
        assertEquals(GenerationResult.Saved, conversations.review(proposed.inferences[0].id, InferenceState.ACCEPTED))
        assertEquals(GenerationResult.Saved, conversations.review(proposed.inferences[1].id, InferenceState.ACCEPTED, "Memória familiar"))
        assertEquals(GenerationResult.Saved, conversations.review(proposed.inferences[2].id, InferenceState.REFUSED))
        val reviewed = conversations.current().profile
        assertEquals(DeclaredPreferences("Poesia", "Memória familiar"), reviewed.effective())
        assertEquals("Memória", reviewed.inferences[1].originalText)
        assertTrue(reviewed.inferences[1].source.contains("Análise"))
        assertEquals(InferenceState.REFUSED, reviewed.inferences[2].state)
        assertEquals(1, conversations.current().analyses.size)
    }

    @Test fun concurrentGenerationsAreRejectedAndFailureKeepsThePreviousConversationWithoutRetry() = runTest {
        val store = MemoryConversationStore()
        val provider = ControlledProfileProvider()
        val gate = GenerationPolicy()
        val conversations = ProfileConversations(store, provider, gate)
        val other = ProfileConversations(store, provider, gate)
        val id = conversations.start("Concorrência")!!
        val first = conversations.prepare(GenerationKind.CONVERSATION, "Primeiro", "", id)!!
        val second = other.prepare(GenerationKind.CONVERSATION, "Segundo", "", id)!!
        provider.wait = CompletableDeferred()
        provider.fail = true
        val inFlight = async { conversations.send(first.id, true) }
        runCurrent()
        assertTrue(conversations.busy.value)
        assertEquals(GenerationResult.Busy, other.send(second.id, true))
        assertEquals(1, provider.requests.size)
        provider.wait!!.complete(Unit)
        assertEquals(GenerationResult.Failed, inFlight.await())
        assertEquals(GenerationResult.PreviewRequired, conversations.send(first.id, true))
        assertTrue(conversations.current().conversations.single().turns.isEmpty())
        assertFalse(conversations.busy.value)
        assertEquals(1, provider.requests.size)
    }

    @Test fun anEstimateAboveTheReadersPerRequestLimitNeedsSeparateConfirmation() = runTest {
        val provider = ControlledProfileProvider()
        val conversations = ProfileConversations(MemoryConversationStore(), provider)
        val id = conversations.start("Custo")!!
        assertEquals(GenerationResult.Invalid, conversations.configureCostLimit(BigDecimal("-1")))
        assertEquals(GenerationResult.Saved, conversations.configureCostLimit(BigDecimal("0.01")))
        provider.cost = BigDecimal("0.02")
        val preview = conversations.prepare(GenerationKind.CONVERSATION, "Pedido", "", id)!!
        assertEquals(BigDecimal("0.01"), preview.costLimit)
        assertEquals(BigDecimal("0.02"), preview.estimatedCost)
        assertEquals(GenerationResult.CostConfirmationRequired, conversations.send(preview.id, true))
        assertTrue(provider.requests.isEmpty())
        assertEquals(GenerationResult.Saved, conversations.send(preview.id, true, confirmAboveLimit = true))
        provider.cost = null
        val unknown = conversations.prepare(GenerationKind.CONVERSATION, "Outro pedido", "", id)!!
        assertNull(unknown.estimatedCost)
        assertEquals(BigDecimal("0.01"), conversations.current().costLimit)
    }

    @Test fun pausingSkippingAndDeletingOneConversationNeverRewritesTheProfile() = runTest {
        val store = MemoryConversationStore()
        val provider = ControlledProfileProvider()
        val conversations = ProfileConversations(store, provider)
        val first = conversations.start("Primeira")!!
        val second = conversations.start("Segunda")!!
        val before = conversations.current().profile
        assertEquals(GenerationResult.Saved, conversations.pause(first, true))
        assertNull(conversations.prepare(GenerationKind.CONVERSATION, "Pergunta", "", first))
        assertEquals(GenerationResult.Saved, conversations.pause(first, false))
        val preview = conversations.prepare(GenerationKind.CONVERSATION, "Pule a pergunta anterior", "", first)!!
        conversations.discardPreview()
        assertEquals(GenerationResult.PreviewRequired, conversations.send(preview.id, true))
        assertEquals(GenerationResult.ConfirmationRequired, conversations.delete(first))
        assertEquals(GenerationResult.Saved, conversations.delete(first, confirmed = true))
        assertEquals(listOf(second), conversations.current().conversations.map { it.id })
        assertEquals(before, conversations.current().profile)
        assertTrue(provider.requests.isEmpty())
    }

    @Test fun onlyTheReviewedCurrentRequestAndSummaryReachTheProviderOnce() = runTest {
        val store = MemoryConversationStore()
        val provider = ControlledProfileProvider()
        val conversations = ProfileConversations(store, provider)
        val id = conversations.start("Minha conversa")!!
        assertTrue(provider.requests.isEmpty())
        val preview = conversations.prepare(GenerationKind.CONVERSATION, "Pergunte sobre poesia", "Gosto de poesia", id)!!
        assertTrue(provider.requests.isEmpty())
        assertEquals(GenerationResult.Saved, conversations.send(preview.id, authorize = true))
        assertEquals(listOf(GenerationInput(GenerationKind.CONVERSATION, "Pergunte sobre poesia", "Gosto de poesia")), provider.requests)
        assertEquals(GenerationResult.PreviewRequired, conversations.send(preview.id, authorize = true))
        val next = conversations.prepare(GenerationKind.CONVERSATION, "Outra pergunta", "Resumo corrigido", id)!!
        assertEquals(GenerationResult.AuthorizationRequired, conversations.send(next.id))
        assertEquals(GenerationResult.Saved, conversations.send(next.id, authorize = true))
        assertEquals(GenerationInput(GenerationKind.CONVERSATION, "Outra pergunta", "Resumo corrigido"), provider.requests.last())
        assertEquals(2, conversations.current().conversations.single().turns.size)
        assertEquals(DeclaredPreferences(), conversations.current().profile.declared)
    }
}

private class ControlledProfileProvider : ProfileGenerationProvider {
    val requests = mutableListOf<GenerationInput>()
    var cost: BigDecimal? = null
    var wait: CompletableDeferred<Unit>? = null
    var fail = false
    var reply = ProfileReply("Que tipo de poesia você procura?")
    override fun estimate(input: GenerationInput): BigDecimal? = cost
    override suspend fun generate(input: GenerationInput): ProfileReply {
        requests += input
        wait?.await()
        if (fail) throw java.io.IOException("Controlled failure")
        return reply
    }
}

private class MemoryConversationStore(profile: ReaderProfile = ReaderProfile()) : ConversationStore {
    private var workspace = ConversationWorkspace(profile = profile)
    override suspend fun current() = workspace
    override suspend fun putConversation(conversation: ProfileConversation) {
        workspace = workspace.copy(conversations = workspace.conversations.filterNot { it.id == conversation.id } + conversation)
    }
    override suspend fun deleteConversation(id: String) {
        workspace = workspace.copy(conversations = workspace.conversations.filterNot { it.id == id })
    }
    override suspend fun putAnalysis(analysis: ProfileAnalysis) { workspace = workspace.copy(analyses = workspace.analyses + analysis) }
    override suspend fun putInference(inference: ProfileInference) {
        workspace = workspace.copy(profile = workspace.profile.copy(inferences =
            workspace.profile.inferences.filterNot { it.id == inference.id } + inference))
    }
    override suspend fun putCostLimit(limit: BigDecimal?) { workspace = workspace.copy(costLimit = limit) }
    override suspend fun <T> transaction(block: suspend () -> T): T {
        val before = workspace
        try { return block() } catch (failure: Exception) { workspace = before; throw failure }
    }
}
