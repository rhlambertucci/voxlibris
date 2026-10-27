# Verificação da #36 — PDF textual em fluxo

Data: 27/10/2026. Base: `293c523`. Branch: `feat/36-leitura-pdf`.

## Evidência automatizada

- `:app:compileDebugKotlin` e testes focados `br.com.voxlibris.reader.*`: passaram. Novos testes escritos primeiro com falha observada, depois implementação por fatias: lacuna/limite, ordem/hifens/notas e limpeza conservadora.
- Suíte completa `:app:testDebugUnitTest`: **84 testes, zero falhas**.
- `:app:lintDebug`: passou, sem erros. Houve uma primeira falha no `local.properties` não versionado por escape de drive Windows; corrigida e análise refeita. Avisos existentes não bloqueiam o CI.
- `:app:connectedDebugAndroidTest`, classes `PdfPersistenceTest`, `EpubPersistenceTest`, `EpubReaderUiTest`: **9 testes, zero falhas**, em emulador Android 16/API 36, WebView 153.0.8010.36.
- O corpus PDF real percorreu uma coluna, múltiplas colunas, ordem invertida, hifens, anotações, outline e páginas sem texto. Foram verificados cópia privada após remoção do original, ocorrência repetida exata após reabrir Room, migração v9→v10, substituição com revisão, volta ao hash conhecido, troca PDF/EPUB e preservação após falhas de cópia/commit e PDF inválido.
- Regressão EPUB confirmou persistência, rollback/migração anterior e navegação real Readium com notas, capítulos, aparência e recriação da Activity.

O primeiro ensaio PDF encontrou timeout: callbacks enviados por `View.post` a um WebView não anexado aguardavam anexação. A ponte agora entrega callbacks pelo `Handler` da thread principal. O timeout interno retorna falha de importação e não deixa o formulário ocupado como se tivesse ocorrido cancelamento externo. Os ensaios acima foram executados após a correção.

## Percurso manual no emulador

Com livro autoral `QA36-PDF`, sugestões online desligadas e emulador em modo avião: importar `gap.pdf` por Downloads/SAF, remover o original por adb, abrir a cópia no leitor, navegar até a página sem texto, alternar Papel/Noturno e aumentar fonte. Conferidos texto em fluxo, aviso de limite anterior à página 2, marcador explícito de lacuna, controles alcançáveis e retomada no Início após encerrar o processo. Capturas Papel e Noturno inspecionadas visualmente; sem truncamento dos avisos ou dos controles nas capturas. Nenhum TTS, login, inferência ou pedido bibliográfico foi iniciado nesse percurso.

Uma segunda amostra autoral temporária, com página longa e anotação, verificou substituição/revisão de identidade, rolagem, abertura/fechamento da nota mantendo o trecho visível e seleção da página atual no diálogo. Esta última operação agora retorna visualmente ao início, coerente com o ponto confirmado, em vez de apenas atualizar a persistência. Após o ajuste, compilação, testes focados do leitor e lint passaram novamente; o novo APK foi reinstalado no emulador e a seleção retornou de `Linha 04` para `Linha 00`, com captura final inspecionada.

## Revisão interna

Revisores separados para Standards e Spec, na execução de `implement`, sobre a base confirmada `293c523`. Standards: zero violações documentadas, uma sugestão opcional de extrair a chave marginal repetida em `PdfIndex`; mantida como melhoria de manutenção, sem defeito funcional demonstrado. Spec: nenhum defeito adicional identificado no código; demonstração física permanece bloqueante para o aceite da Issue. A revisão interna não comprova a auditoria independente em nova thread exigida antes de PR.

## Pendências de aceite

O **S24 FE físico não estava conectado**. Permanecem pendentes demonstração/parecer humano no aparelho, leitura de PDFs representativos do usuário, notas/outline e substituição no percurso completo físico, pouco espaço real e limites observados nesses arquivos. Nenhuma medição de memória, bateria ou desempenho prolongado foi produzida nesta fatia. O emulador/corpus autoral não comprova suporte universal a PDF nem substitui esse aceite.

Roteiro, contratos, versão/licenças e limitações: [READING-PDF.md](READING-PDF.md). A Issue permanece aberta até cumprir os gates de revisão independente e aceite aplicáveis.
