# Leitura silenciosa de EPUB — #35

Nos detalhes de um livro, **Adicionar EPUB** abre o seletor Android. **Substituir EPUB** conserva o cadastro, capa, coleções, avaliação e histórico. A importação guarda uma cópia privada; a permissão sobre o original não precisa persistir. **Ler EPUB** abre uma Activity dedicada, com capítulos/partes, fonte, Papel/Noturno, páginas anterior/próxima e notas sob demanda. O Início oferece **Retomar leitura** para o último documento aberto. Abrir, navegar ou alcançar o fim não escreve na situação nem no histórico de leituras.

## Contratos e persistência

`ReadingSessions` é a fronteira pública dos casos de uso `import`, `open`, `checkpoint` e `documents`. `SessionStore` delimita Room; `EpubReader` delimita validação/extração do documento. Não há fachada universal de testes, síntese, player ou autenticação nessa sessão.

A importação escreve em arquivo temporário no diretório privado `files/documents`, sincroniza o descritor, valida o EPUB, calcula SHA-256 dos bytes e publica por renomeação atômica no mesmo diretório. Só depois associa o hash ao livro em uma transação Room. Uma falha não substitui a associação ou o ponto anterior. Arquivos publicados são imutáveis e identificados pelo hash, sem usar o nome recebido como caminho. Uma interrupção após publicar e antes do commit pode deixar uma cópia sem associação; não é reaplicada ao cadastro. As cópias anteriores são conservadas nesta fatia para recuperar pontos após reimportação; administração/exclusão de armazenamento pertence à fatia própria da spec.

O esquema v9 acrescenta `book_documents`, `reader_points` e `reader_appearance` por `AutoMigration(8,9)`, sem fallback destrutivo. Documentos e pontos têm chave estrangeira para o livro. Pontos são identificados por livro e SHA-256; trocar de arquivo não os sobrescreve. Uma edição diferente sem ponto conhecido exige revisão explícita e começa na narrativa, sem reaplicar o ponto de outra edição. Reimportar os mesmos bytes recupera o ponto conhecido. Índice incompatível também exige revisão. O hash é conferido ao abrir, antes de usar o ponto.

Cada sentença referencia recurso XHTML, ordinal de bloco e de sentença, seletor estrutural do DOM e intervalo UTF-16 no texto fonte, além do localizador Readium serializado e da versão do índice. O texto normalizado conserva hifens e só colapsa espaços. O intervalo original inclui a contagem dos nós inline, distinguindo repetições no mesmo recurso. O adaptador visual usa `Range` nos nós fonte, sem procurar a primeira ocorrência textual ou modificar o EPUB. O esquema reserva a identidade necessária ao futuro áudio, mas não inventa segmento de mídia para leitura silenciosa.

O ponto só muda em navegação; mudanças de aparência e notas não o substituem. Fonte e tema persistem separadamente. As notas identificadas por `epub:type=noteref` são apresentadas fora do navegador; rodapés e notas tipados não entram no índice narrativo. Para o início, têm prioridade os landmarks `bodymatter` e o `guide` `text`; em sua ausência usa-se o corpo tipado ou uma heurística conservadora de títulos e parágrafos. Sem metadados semânticos confiáveis, não há detector universal de início narrativo; todas as partes do spine e o sumário continuam acessíveis.

## Dependências e limites

- Readium shared/streamer/navigator **3.1.2**, BSD-3-Clause: [código da versão](https://github.com/readium/kotlin-toolkit/tree/3.1.2), [abertura de publicações](https://github.com/readium/kotlin-toolkit/blob/3.1.2/docs/guides/getting-started.md), [Navigator e ciclo de vida](https://github.com/readium/kotlin-toolkit/blob/3.1.2/docs/guides/navigator/navigator.md). Esta versão usa Kotlin 2.1.21; o aplicativo compila com Kotlin 2.2.10/JDK 17/SDK 36. O desugaring exigido pelos AARs está habilitado com `desugar_jdk_libs` 2.1.5; Fragment KTX 1.8.7 é dependência explícita do host.
- jsoup **1.23.2**, MIT: substitui a versão transitiva 1.18.1. O OSV indicou GHSA-65r4-943x-97jj (exaustão de memória no parser XML, corrigida em 1.23.2) e [GHSA-pmhh-3w7g-xqp8](https://github.com/jhy/jsoup/security/advisories/GHSA-pmhh-3w7g-xqp8) (Cleaner/custom Safelist, corrigida em 1.23.1). A segunda API não é usada pelo aplicativo. Consulta de 27/10/2026 não retornou advisories para 1.23.2 nem para as novas coordenadas diretas Readium/Fragment/desugaring; cobertura do catálogo não é garantia de ausência de falhas. Licenças acompanham o APK em `assets/licenses/`.

EPUB local com conteúdo textual estático, sem DRM. Conteúdo ativo, quadros, mídia embutida e referências remotas de recursos são rejeitados, preservando o arquivo anterior. Não há obtenção de modelos, síntese ou reprodução. O cliente HTTP do Readium recusa pedidos; os WebViews também bloqueiam carregamentos de rede e acesso direto a arquivos/content providers. Links externos não abrem sites. Há limites defensivos de 10.000 entradas ZIP, 8 MB por recurso textual e 64 MB de texto inspecionado, com erro explícito ao exceder; não se apresenta conteúdo truncado como completo. PDF e áudio pertencem a outras fatias. Consulta adicional ao OSV das **162 coordenadas Maven únicas resolvidas** em `debugRuntimeClasspath`, em 27/10/2026: nenhuma vulnerabilidade conhecida retornada; isso não elimina os limites de cobertura do catálogo.

## Verificação

O corpus autoral está em `app/src/androidTest/assets/epub/`, reconstruído por `python test-data/build-epub-corpus.py`. Contém créditos, sumário/landmark, dois capítulos, frases repetidas, nós inline, hifens e nota. Não usa livros pessoais.

- `ReadingSessionsTest`: casos de uso com dublê da persistência/extração e arquivos reais; identidade, substituição, falha de cópia, revisão, ponto incompatível, eventos atrasados, corrupção e proteção de notas/aparência.
- `EpubSessionsTest`: os mesmos casos de uso com indexador ZIP/XHTML real e corpus; narrativa inclusive após créditos no mesmo recurso, texto direto de body/section e de blocos pais antes/depois de filhos, repetições inclusive no mesmo bloco, hifens e rejeição de conteúdo ativo/remoto. Segmentos dos pais são separados em ordem de fonte, sem duplicar o texto dos filhos; seus deslocamentos continuam relativos ao DOM original.
- `EpubPersistenceTest`: Readium + Room + arquivos reais; importação pela URI real do provedor de Downloads no Android, exclusão do original, reabertura, migração v8→v9, preservação de dados e rollback/falha real de publicação no filesystem. O caso MediaStore Downloads roda a partir da API 29; o fluxo de produção usa o seletor SAF, disponível no minSdk do aplicativo. Falhas provocadas não equivalem a esgotar fisicamente o armazenamento do aparelho.
- `EpubReaderUiTest`: navegador Readium real, controles Compose, nota tipada oculta no fluxo e aberta pelo link, capítulos, aparência e recriação da Activity. A apresentação da nota é ajustada apenas no DOM renderizado, mantendo o EPUB original e a contagem dos nós fonte. Não substitui aceite físico.
- `EpubProcessPersistenceTest`: escrita e leitura em processos separados de instrumentação. Com os APKs instalados, execute `./verify-epub-process-persistence.ps1 -Serial <serial> -Adb <adb>`; o original é apagado antes do encerramento do primeiro processo.

```powershell
.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --tests 'br.com.voxlibris.reader.*' --console=plain
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=br.com.voxlibris.EpubPersistenceTest,br.com.voxlibris.EpubReaderUiTest,br.com.voxlibris.EpubProcessPersistenceTest' --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug --console=plain
```

## Aceite físico no S24 FE — pendente

Com o APK de produção desta fatia, em modo avião e sem voz/modelo instalado: cadastrar um livro, importar um EPUB real de Downloads, apagar o original e abrir a cópia. Conferir início narrativo, créditos/sumário acessíveis, capítulos, inline, frases repetidas e hifens; abrir/fechar notas e manter a narrativa. Alterar fonte e alternar Papel/Noturno; voltar ao Início, retomar, encerrar o processo e reabrir. Reimportar o mesmo arquivo e recuperar a ocorrência exata; importar outra edição, cancelar a revisão e depois confirmá-la. Conferir avaliação, capa, coleções, histórico e situação intactos. Repetir com pouco espaço e arquivo inválido, preservando o anterior. A evidência do emulador e dos protótipos não comprova esse aceite.
