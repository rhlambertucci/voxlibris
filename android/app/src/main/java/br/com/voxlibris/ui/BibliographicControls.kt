package br.com.voxlibris.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.voxlibris.catalog.*

@Composable
internal fun BibliographicControls(state: CatalogState, model: CatalogViewModel) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().toggleable(value = state.onlineSuggestions, enabled = !state.busy,
            role = Role.Switch, onValueChange = model::onlineSuggestions), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Sugestões online", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked = state.onlineSuggestions, onCheckedChange = null, enabled = !state.busy)
        }
        Text("Ao digitar, envia somente título, autoria e ISBN ao Open Library. Você pode desligar as sugestões e cadastrar manualmente.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.searching) Text("Buscando correspondências…", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (state.previewing) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Preparando prévia e capa. Você pode continuar editando ou salvar manualmente.")
            TextButton(onClick = model::cancelBibliographicPreview, enabled = !state.busy) { Text("Cancelar prévia") }
        }
        val preview = state.bibliographicPreview
        if (preview != null) {
            BibliographicReview(preview, state.busy, model)
        } else if (!state.previewing) {
            when (val result = state.bibliographicSearch) {
                is BibliographicSearch.Found -> {
                    Text("Correspondências · Open Library", style = MaterialTheme.typography.titleMedium)
                    result.matches.forEach { match ->
                        OutlinedButton(onClick = { model.previewBibliography(match) }, enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Revisar: ${match.metadata.title}")
                                Text(match.metadata.author.ifBlank { "Autor desconhecido" })
                                Text("Open Library · ${match.key.substringAfterLast('/')}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                BibliographicSearch.Empty -> Text("Nenhuma correspondência. Continue preenchendo manualmente.",
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                BibliographicSearch.Failed -> {
                    Text("Não foi possível consultar o catálogo. Seus campos foram preservados; continue manualmente ou tente a busca novamente.",
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    TextButton(onClick = model::searchBibliography, enabled = !state.busy) { Text("Tentar busca novamente") }
                }
                null -> Unit
            }
        }
        state.draft?.bibliographicSource?.takeIf { it.isNotBlank() }?.let {
            Text("Fonte escolhida: $it\nSuas correções são preservadas; não há atualização automática.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun BibliographicReview(preview: BibliographicPreview, busy: Boolean, model: CatalogViewModel) {
    var useCover by rememberSaveable(preview.match.key) { mutableStateOf(preview.metadata.cover != null) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider()
        Text("Revisar correspondência", style = MaterialTheme.typography.titleLarge)
        Text("Confira os dados. Incorporar preenche os campos disponíveis; depois você pode corrigir tudo antes de Salvar livro.")
        val metadata = preview.metadata
        listOf("Título" to metadata.title, "Autoria" to metadata.author, "Sinopse" to metadata.synopsis,
            "Gênero" to metadata.genre, "Idioma" to metadata.language, "Editora" to metadata.publisher,
            "Ano" to metadata.year, "ISBN" to metadata.isbn).forEach { (label, value) ->
            if (value.isNotBlank()) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value)
            }
        }
        Text("Fonte: ${preview.match.source}", style = MaterialTheme.typography.bodySmall)
        if (preview.detailsUnavailable) Text("Dados adicionais indisponíveis. Você pode incorporar o título e a autoria identificados ou continuar manualmente.")
        if (metadata.cover != null) {
            Cover(metadata.cover, Modifier.size(100.dp, 144.dp))
            Row(Modifier.fillMaxWidth().toggleable(value = useCover, enabled = !busy, role = Role.Checkbox,
                onValueChange = { useCover = it }), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = useCover, onCheckedChange = null, enabled = !busy)
                Text("Usar capa online; desmarque para manter a capa atual", Modifier.weight(1f))
            }
        } else Text("Capa indisponível. A capa atual será mantida; você pode escolher uma imagem do aparelho ou continuar sem capa.")
        Button(onClick = { model.incorporateBibliography(useCover) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text("Incorporar ao rascunho")
        }
        TextButton(onClick = model::cancelBibliographicPreview, enabled = !busy) { Text("Continuar sem incorporar") }
        HorizontalDivider()
    }
}
