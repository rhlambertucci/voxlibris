# Leitura silenciosa de PDF — #36

Nos detalhes do livro, **Adicionar PDF** importa uma cópia privada. **Ler PDF** abre texto em fluxo, com fonte, Papel/Noturno, páginas, capítulos do outline e anotações textuais sob demanda. Não depende de voz, conta ou internet. A diagramação original não é preservada. Abrir ou chegar ao fim não altera situação/histórico de leitura.

**Conferir extração** apresenta limites e páginas sinalizadas, inclusive quando nenhuma anomalia foi detectada. Páginas sem texto, falhas de extração e ordem suspeita permanecem acessíveis. **Conferir ou substituir PDF**, nos detalhes, permite escolher novamente o mesmo arquivo ou outra edição: os mesmos bytes recuperam seu ponto; identidade diferente exige revisão explícita ao abrir. Cadastro, capa, coleções, avaliação e histórico permanecem. Falha de cópia, extração ou commit mantém a associação/ponto anterior.

## Contratos e persistência

`ReadingSessions.import/open/checkpoint/documents` continuam sendo os casos de uso públicos. `BookFileReader` escolhe EPUB/PDF pelos bytes, sem confiar no nome recebido. `PdfExtractor` delimita PDF.js; `PdfIndex` normaliza e indexa o resultado. O contêiner de conteúdo existente `EpubContent` agora também admite metadados PDF; a sessão/identidade/ponto são compartilhados, sem uma segunda persistência paralela.

`SilentSession.canNarrate(point)` retorna falso para pontos inválidos e para qualquer página a partir da **primeira** página sinalizada, mesmo após navegação visual além dela. `content.pdf.narrationStopPage` e `pages[].problems` expõem a parada e seus motivos. A integração de áudio da [#40](NARRATION-PDF.md) aplica esse contrato antes da reprodução e da síntese antecipada. A leitura visual continua disponível, incluindo marcadores explícitos para páginas sem texto. O limite é recalculado da cópia verificada ao abrir; confirmar uma edição não remove problemas detectados.

Pontos identificam SHA-256, página (`pdf:N`), bloco normalizado, ordinal da sentença, intervalo UTF-16 e versão do índice. Frases repetidas têm pontos distintos. O ponto confirmado é guardado na navegação/toque em frase; abrir notas e mudar aparência não o substituem. Fonte e tema usam as configurações existentes. Início retoma EPUB e PDF.

A migração Room **v9→v10** acrescenta somente `book_documents.format`, com padrão `EPUB`, preservando documentos/pontos anteriores. Arquivos privados são imutáveis por hash, com extensão `.pdf` ou `.epub`; os EPUBs anteriores conservam seus caminhos. Publicação atômica e commit Room permanecem separados: falha não aponta para uma cópia parcial; arquivo publicado sem associação após falha pode permanecer órfão. A administração de armazenamento pertence à fatia própria.

## Extração conservadora e limites

- A ordem entregue pelo PDF.js é preservada. Saltos verticais para cima, espaços horizontais muito amplos na mesma linha e texto rotacionado/RTL sinalizam ordem suspeita; não há reorganização automática de colunas. U+FFFD e controles inesperados sinalizam extração. Essas heurísticas podem produzir falsos positivos e não detectam todo problema.
- Páginas sem itens textuais e páginas cujo processamento falhou recebem problemas e marcador visível. Não há OCR. Um arquivo inteiramente sem texto ainda pode ser aberto para consultar seus avisos, sem permissão para narrar.
- Limpeza restrita a itens marginais curtos, na mesma posição e repetidos em **todas** as páginas de um documento com pelo menos três páginas; paginação arábica somente com sequência completa coincidente com os números físicos, na margem inferior. Outros cabeçalhos/números permanecem. Não é um detector editorial universal.
- Hifens são preservados, inclusive antes de quebra de linha; espaços são normalizados. Anotações PDF `Text`/`FreeText` ficam sob demanda e não entram na narrativa. Notas desenhadas como texto comum não são identificadas automaticamente e permanecem no fluxo; nenhum resolvedor universal de notas foi prometido. Outline com destinos locais fornece capítulos; páginas sempre continuam navegáveis.
- Limites defensivos: arquivo de até 100 MB, 2.000 páginas, 4 milhões de caracteres extraídos e resultado serializado de até 16 milhões de caracteres, com timeout de 120 segundos por inspeção. Exceder um limite rejeita a importação sem substituir a anterior. Não são medidas de desempenho nem promessa de suporte a qualquer documento desse tamanho.

## PDF.js e isolamento

Distribuição oficial **6.4.299**, Apache-2.0: [release](https://github.com/mozilla/pdf.js/releases/tag/v6.4.299), [API](https://mozilla.github.io/pdf.js/api/draft/api.js.html). `getDocument`, `getTextContent`, `getAnnotations`, `getOutline` e destinos locais são usados para extração. O APK inclui os módulos, cmaps, fontes padrão e recursos wasm da distribuição, com suas licenças; não baixa código durante a leitura. Não usa o viewer nem executa JavaScript do documento, ações, anexos ou links. O worker é carregado no próprio contexto isolado de extração, sem Worker externo.

WebView de extração sem acesso a arquivos/content providers, com rede bloqueada e interceptação que permite apenas recursos empacotados e a cópia atualmente inspecionada em uma origem HTTPS sintética. Qualquer outro pedido recebe 403. A ponte nativa só recebe conclusão/falha, sem fornecer acesso ao acervo. O texto é exibido como `Text` Compose, nunca HTML executável. A versão atual do WebView é requisito efetivo para os módulos JavaScript; WebView incompatível resulta em erro de importação, preservando dados.

Origem: `pdfjs-6.4.299-dist.zip`, obtido da release acima. SHA-256 do ZIP: `f2245eb7ef3f674c872fe568a177bfec15874f5c034613e55d8e307f93ebd86d`.

- `pdf.mjs`: `3ab3d2fee1200547309d5f5e4116066a1ccb6277451b9533aebe618530eb62ca`
- `pdf.worker.mjs`: `07ceb740d746e5d9012fcf9f27d5c7dea09f7d2f5e74f5c8109e5787551a2333`

Consulta OSV em 27/10/2026 para `npm/pdfjs-dist@6.4.299`: nenhum advisory retornado. Isso não comprova ausência de vulnerabilidades. A licença principal está em `assets/licenses/pdfjs-6.4.299.txt`; licenças de fontes e wasm acompanham seus diretórios.

## Verificação e aceite

Corpus autoral em `app/src/androidTest/assets/pdf/`, reconstruído por `python test-data/build-pdf-corpus.py`: uma coluna, colunas intercaladas, ordem invertida, lacuna e arquivo sem texto, além de hifens, repetição, cabeçalho/paginação, outline e anotação.

`PdfSessionsTest` verifica os casos de uso com extração/persistência substituídas: lacunas, limite de narração, retomada, ordem, hifens, notas e limpeza restrita. `PdfPersistenceTest` usa PDF.js no WebView Android, PDFs reais, arquivos privados e Room em disco: corpus, reabertura, identidade/substituição, troca EPUB/PDF, falhas de cópia/commit e migração v9→v10. Falhas provocadas não equivalem a esgotar fisicamente o disco. Regressões EPUB continuam cobertas por seus testes existentes.

```powershell
.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --tests 'br.com.voxlibris.reader.*' --console=plain
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=br.com.voxlibris.PdfPersistenceTest' --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug --console=plain
```

**Aceite físico no S24 FE Android 16: pendente.** Em modo avião, sem voz instalada: importar PDF textual de Downloads, apagar o original, ler a cópia, percorrer páginas e outline, conferir notas e avisos; alterar fonte e Papel/Noturno; retomar pelo Início e após encerrar o processo. Conferir frase repetida exata; reimportar os mesmos bytes, trocar edição e cancelar/confirmar revisão; substituir arquivo problemático por fonte adequada. Conferir cadastro, avaliação, coleções e histórico intactos. Repetir com corpus de colunas, ordem invertida e página sem texto, arquivo inválido e pouco espaço. Registrar limites encontrados, sem extrapolar o corpus ou o emulador para qualquer PDF. Não instalar no aparelho pessoal sem um ensaio autorizado.
