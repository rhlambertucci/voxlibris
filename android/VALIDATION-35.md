# Validação da implementação #35

Branch: `feat/35-leitura-epub-silenciosa`. Base fixa: `b79a2d250454178a0e59beefb8fae12c370a7a58`. Implementação inicial `d25d7f3`, preservação da indicação sem narração `5c7095f`, correções da revisão `223bd65`, apresentação das notas sob demanda e importação Android por Downloads `90831c7`.

## Standards

Revisão interna separada por subagente, somente leitura, em `git diff b79a2d2...5c7095f`:

> **Recomendado — observação de estado por canal lateral no teste de sessão.** Em `ReadingSessionsTest.kt`, `assertEquals("book", store.active("book")!!.bookId)` verifica diretamente o dublê de persistência. A regra “Tests verify behavior through public interfaces” e o antipadrão “Implementation-coupled” da skill TDD exigem observar o resultado pela seam aprovada, `ReadingSessions`. Usar `opened.session.document.bookId` conserva a verificação da identidade sem depender da organização interna do armazenamento.
>
> Nenhum achado bloqueante nem smell adicional com impacto suficiente para recomendar alteração.

**Tratamento:** corrigido em `223bd65`; a asserção agora consulta a sessão devolvida pelo caso de uso. As fixtures que semeiam um ponto obsoleto continuam sendo preparação de cenário na fronteira do armazenamento, não verificação lateral do resultado.

## Spec

Revisão interna separada por subagente, somente leitura, no mesmo diff, contra #35 e #24:

> **Bloqueante — início narrativo parcial.** “Começar EPUB na narrativa, mantendo créditos, sumário e demais partes acessíveis”. Uma seção `epub:type="bodymatter"` identificava somente o recurso XHTML; o bloco inicial dependia de fragmento em landmark/guide. Num XHTML com créditos seguidos de seção narrativa sem esse link, a sessão começava nos créditos.
>
> **Bloqueante — trechos visíveis ficam sem identidade persistível.** “Persistir localização capaz de distinguir ocorrências repetidas e relacionar fonte, bloco normalizado, sentença e localizador”. O filtro eliminava div/li/blockquote com filhos blocos, perdendo texto próprio fora desses filhos. Texto direto em body/section também ficava ausente; o conteúdo era exibido pelo Readium, mas não podia produzir checkpoints nesses trechos.
>
> Não foi identificada expansão indevida de escopo. O aceite físico está explicitamente pendente; a documentação não o apresenta como cumprido.

**Tratamento:** ambos corrigidos em `223bd65`. O início usa a extensão da região semântica no DOM mesmo sem landmark. A travessia indexa sequências de texto em ordem, atribui cada nó ao bloco mais próximo e separa texto do pai antes/depois de filhos, conservando os deslocamentos originais. Os testes `bodymatter section in one resource starts after its credits` e `all text around nested blocks stays in order and can be resumed` falharam antes da correção e passaram depois. O teste adicional de repetição no mesmo bloco confere o segundo deslocamento e a retomada.

Totais da revisão: Standards **1 recomendado**, corrigido; Spec **2 bloqueantes**, corrigidos. Não houve segunda revisão dos subagentes após as correções; a validação das correções foi feita pelo implementador com testes de regressão.

## Evidências automatizadas

- `:app:compileDebugKotlin`, APK de aplicação e APK de instrumentação compilados.
- Suíte JVM completa após correções: **81 testes, zero falhas**.
- `:app:lintDebug`: **zero erros**, 15 avisos de versões/estilo, sem baseline ou supressão para esconder incompatibilidade de API. A leitura limitada de recursos usa APIs compatíveis com `minSdk 26`.
- `EpubPersistenceTest`: Readium/Room/arquivos reais, original apagado, reabertura, preservação de dados, migração v8→v9 e falhas de banco/filesystem. Um teste adicional usa uma URI real do provedor Android de Downloads, passa por `CatalogViewModel.importDocument`, apaga a origem via ContentResolver e abre a cópia privada.
- `EpubReaderUiTest`: Readium real em emulador Android 16; nota tipada oculta no fluxo, abertura pelo link sob demanda, fonte/temas, capítulos, posição visível após recriação e estado Quero ler preservado. Não instala voz/modelo nem executa TTS.
- OSV: 162 coordenadas únicas resolvidas, nenhuma vulnerabilidade conhecida retornada na consulta de 27/10/2026. Licenças Readium/jsoup incluídas no APK.

A execução ampla inicial encontrou uma regressão do rótulo Sem narração (corrigida em `5c7095f`) e duas falhas intermitentes em `ConversationsUiTest`/`SuggestionsUiTest`. A repetição isolada dessas duas classes passou nos quatro testes, sem alterar código ou testes dessas funcionalidades. A execução ampla seguinte passou com **72 testes instrumentados**, sem falhas. Após acrescentar o caso de URI de Downloads e ajustar a apresentação das notas, a execução focal final passou com **6 testes EPUB** (4 de persistência/importação, 1 de UI e 1 de reabertura), incluindo o teste adicional de Downloads. Esses números incluem testes repetidos; não representam 78 testes Android distintos.

O script `verify-epub-process-persistence.ps1`, executado novamente com os APKs finais, passou nas duas fases: **write** e **read**, cada uma com `OK (1 test)`. O script encerrou o processo entre as fases; a fase read encontrou a cópia privada e a segunda ocorrência narrativa sem o arquivo original. O teste JVM de corpus também cobre frases repetidas dentro de um único bloco.

Capturas dos temas foram inspecionadas no emulador; controles mantêm o sistema visual existente, e as barras do sistema acompanham o tema. A inspeção revelou a necessidade de ocultar notas tipadas no fluxo visual: `90831c7` aplica isso apenas no DOM renderizado, sem alterar bytes do EPUB ou deslocamentos fonte. O teste de UI verifica a altura nula da nota no fluxo e sua abertura sob demanda antes de conferir o ponto preservado.

## Limites e próxima validação

Aceite físico no S24 FE **pendente**. O roteiro completo está em [READING-EPUB.md](READING-EPUB.md). Exaustão física de armazenamento, todos os EPUBs existentes e comportamento de outros aparelhos não foram comprovados por falhas controladas ou pelo emulador.

Esta é a revisão interna exigida por `implement`; não comprova o gate de revisão independente em nova execução/thread antes de PR. Nenhum PR, push, merge ou encerramento da Issue foi realizado nesta implementação.
