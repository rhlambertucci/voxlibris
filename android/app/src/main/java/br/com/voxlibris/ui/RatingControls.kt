package br.com.voxlibris.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import br.com.voxlibris.catalog.Rating

data class RatingDraft(
    val narrative: String = "",
    val fluency: String = "",
    val idea: String = "",
    val impact: String = "",
    val comment: String = "",
) {
    fun toRatingOrNull(): Rating? {
        val fields = listOf(narrative, fluency, idea, impact)
        if (fields.any { !validScoreText(it) }) return null
        val scores = fields.map { it.trim().replace(',', '.').toDoubleOrNull() }
        return Rating(scores[0], scores[1], scores[2], scores[3], comment).takeIf { it.valid }
    }
}

private fun validScoreText(text: String): Boolean = text.isBlank() ||
    (text.trim().matches(Regex("[0-9]+([.,][0-9]+)?")) &&
        text.trim().replace(',', '.').toDoubleOrNull()?.let { Rating(narrative = it).valid } == true)

internal fun Rating.toDraft() = RatingDraft(
    narrative?.toString()?.replace('.', ',').orEmpty(), fluency?.toString()?.replace('.', ',').orEmpty(),
    idea?.toString()?.replace('.', ',').orEmpty(), impact?.toString()?.replace('.', ',').orEmpty(), comment,
)

@Composable
internal fun BookRating(state: CatalogState, model: CatalogViewModel) {
    Text("Avaliação atual", style = MaterialTheme.typography.titleLarge)
    Text("Situação da leitura: ${state.readingHistory.status.label}")
    val draft = state.ratingDraft
    val preview = if (draft == null) state.rating else draft.toRatingOrNull()
    Text(when {
        preview == null -> "Corrija as notas para calcular a média."
        preview.average == null -> "Sem avaliação · 0/4 critérios"
        else -> "Média: ${preview.average!!.toPlainString().replace('.', ',')} · ${preview.filledCount}/4 critérios"
    }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    if (draft == null) {
        listOf("Narrativa" to state.rating.narrative, "Fluidez" to state.rating.fluency,
            "Ideia" to state.rating.idea, "Impacto" to state.rating.impact).forEach { (label, score) ->
            Text("$label: ${score?.toString()?.replace('.', ',') ?: "não avaliado"}",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.rating.comment.isNotEmpty()) Text(state.rating.comment)
        OutlinedButton(onClick = model::editRating,
            enabled = !state.busy && state.readingDraft == null && state.membershipDraft == null) {
            Text(if (state.rating == Rating()) "Avaliar livro" else "Revisar avaliação")
        }
    } else {
        Text("Notas opcionais de 0 a 10, em passos de 0,5. Zero conta; vazio não entra na média. Você pode avaliar sem concluir a leitura.")
        RatingField("Narrativa (opcional)", draft.narrative, !state.busy) { model.changeRating(draft.copy(narrative = it)) }
        RatingField("Fluidez (opcional)", draft.fluency, !state.busy) { model.changeRating(draft.copy(fluency = it)) }
        RatingField("Ideia (opcional)", draft.idea, !state.busy) { model.changeRating(draft.copy(idea = it)) }
        RatingField("Impacto (opcional)", draft.impact, !state.busy) { model.changeRating(draft.copy(impact = it)) }
        OutlinedTextField(value = draft.comment, onValueChange = { model.changeRating(draft.copy(comment = it)) },
            label = { Text("Comentário pessoal (opcional)") }, enabled = !state.busy, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), minLines = 3)
        Text("A média usa pesos iguais e somente as notas preenchidas, com uma casa decimal e empate arredondado para cima.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = model::saveRating, enabled = !state.busy && preview != null) { Text("Salvar avaliação") }
        TextButton(onClick = model::cancelRating, enabled = !state.busy) { Text("Cancelar avaliação") }
    }
}

@Composable
private fun RatingField(label: String, value: String, enabled: Boolean, change: (String) -> Unit) {
    val invalid = !validScoreText(value)
    OutlinedTextField(value = value, onValueChange = change, label = { Text(label) }, singleLine = true,
        enabled = enabled, isError = invalid, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        supportingText = if (invalid) ({ Text("Use 0 a 10 em passos de 0,5 ou deixe em branco.") }) else null)
}
