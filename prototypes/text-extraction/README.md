# Fidelidade textual — experimento descartável

Ticket: [Validar extração e ordem de leitura de EPUB e PDF para narração](https://github.com/rhlambertucci/voxlibris/issues/13). Mapa: [Mapa de decisões — VoxLibris para Android](https://github.com/rhlambertucci/voxlibris/issues/1).

**Estado: evidências entregues para conversa com o leitor; decisão e encerramento pendentes.** Não integrar esta branch em produção.

## Abrir e comparar

Abrir `review.html` com duplo clique. É autocontido, sem servidor, rede ou persistência. Há nove cenários; a escolha de um cenário reinicia as regras. A interface exibe referência, saídas reais, itens retirados e vínculo com página/trechos. As opções de transformação são demonstrações explícitas, não um classificador de layouts confiável.

Roteiro: PDF simples; cabeçalho/hífen/nota; duas colunas; ordem de desenho invertida; página sem texto; hífen lexical dividido; PDF real; EPUB real; EPUB controlado com ordem de ZIP diferente do spine.

## O que foi executado

- **EPUB local de Dom Casmurro:** extração em Python 3.14.5, ZIP + BeautifulSoup XML, na ordem do spine; 13 recursos e 1.788 blocos de títulos/parágrafos/listas. A capa e um recurso final não geram blocos textuais; isso não os classifica automaticamente como falhas. Créditos, sumário e orelha são preservados. O primeiro recurso da narrativa é `OEBPS/Dom_Casmurro_Miolo-5.xhtml`, índice 6 do spine. O programa não executa Readium, CSS/layout, CFI, navegação semântica completa ou DRM. A ofuscação de duas fontes foi apenas identificada no XML; nenhuma fonte ou proteção foi decifrada.
- **PDF local de Dom Casmurro:** todas as 177 páginas foram extraídas por PDF.js 6.4.299, Node 24.15.0/Windows, e por `PdfRenderer.Page.getTextContents()` no S24 FE físico SM-S721B/API 36. Depois de normalizar somente espaços em branco, os resultados são idênticos nas 177 páginas. Isso é concordância entre implementações; não é referência independente da obra inteira. O título e o primeiro parágrafo da página 2 foram transcritos e conferidos contra a página renderizada; acentos e pontuação estão preservados nesse trecho. Diálogos com travessão também aparecem nos trechos inspecionados.
- **Corpus autoral controlado:** seis páginas PDF, com referência escrita antes da extração, e dois capítulos XHTML num ZIP de demonstração. Os PDFs foram renderizados com pypdfium2 5.14.0 e inspecionados visualmente. O ZIP EPUB controlado é fixture estrutural mínima, não foi validado por EPUBCheck e não demonstra conformidade completa do formato.
- **Execução móvel:** bytecode Java compilado com SDK 36, convertido por D8 e executado via `app_process` como UID shell. Não foi instalado um aplicativo novo nem alterado o ensaio de voz existente. O motor de PDF rodou no telefone, não no computador. Este modo não representa sandbox, importação, UI, mídia, bateria ou ciclo de vida de um app final.

As extrações completas dos arquivos pessoais e os originais não são publicados. `evidence/inputs.json` registra hashes e tamanhos; `local/` guarda resultados integrais apenas no computador. A evidência publicada contém o corpus autoral, métricas e trechos da obra em domínio público, sem republicar os documentos editoriais completos. Os originais foram apenas lidos e copiados para o diretório temporário específico do ensaio no telefone.

## Resultados que mudam a decisão

1. **PDF textual simples:** ambos preservam a sequência no caso controlado e no trecho real conferido, incluindo acentos e diálogo. Ambos também incluem o número de página do PDF real. Concordância não comprova que o restante do livro não tenha erros editoriais ou de extração.
2. **Duas colunas:** ambos alternam esquerda/direita por linha, produzindo sequência narrativa errada. Ordenar só por altura mantém esse erro. O modo explícito de duas colunas do demo corrige este caso, mas danifica uma linha justificada do PDF real quando aplicado indiscriminadamente.
3. **Ordem de desenho invertida:** ambos narrariam “Terceiro, Segundo, Primeiro”. Reordenar coordenadas PDF.js por altura corrige este caso. Não há detecção automática validada de quando isso é seguro.
4. **Cabeçalho/rodapé:** o corte de 45 pontos remove o cabeçalho e a paginação do corpus, mantendo a nota que está acima do rodapé. É uma faixa escolhida para a amostra: pode excluir texto legítimo em outros documentos. Itens excluídos continuam visíveis no demo e vinculados ao original.
5. **Hifenização:** unir `extraor-` + `dinária` melhora o texto, mas a mesma regra transforma `guarda-` + `chuva` em `guardachuva`. No PDF real também transforma `dizer-` + `me` em `dizerme`. Não aprovar união indiscriminada por regex. Hífens lexicais e travessões precisam de preservação e ambiguidades precisam de tratamento visível.
6. **Notas:** ambos preservam o marcador e o texto da nota no caso controlado; não a movem semanticamente para o ponto de chamada. A preferência de ouvi-la imediatamente, no fim ou sob demanda depende do leitor. Não foi implementada resolução automática de notas PDF.
7. **Sem texto:** ambos retornam texto vazio na página de figura. O documento continua existindo. Uma página vazia de texto pode ser ilustração ou conteúdo inacessível; não implica automaticamente que o arquivo inteiro seja escaneado. Não há OCR e a aplicação não deve pular esse conteúdo silenciosamente.
8. **EPUB:** o spine vence a ordem física do ZIP. A concatenação de nós inline preserva `extraordinária` dividida por um span, sem criar um espaço dentro da palavra. No livro real, narrar cegamente desde o primeiro item também lê créditos e sumário. A escolha do início não deve apagar esses recursos.

## Retomada e vínculo com o original

PDF.js conserva página, índice dos itens, coordenadas e hash do arquivo. A transformação mantém os índices originais após reordenar e registra os itens excluídos. `evidence/locator-example.json` demonstra resolver um trecho da página 2 no snapshot, não retomar a reprodução em áudio. Mudança de extrator/versão/política exige validar ou invalidar esse snapshot; índice de item não é identificador editorial estável.

No EPUB, o ensaio registra href, posição no spine, ordinal de bloco, id quando presente, offset e hash. Não é um Locator/CFI Readium. Retomada após matar processo, offset do ponto audível, destaque na página e continuidade entre capítulos não foram testados. A chamada Android testada retornou um bloco de texto por página e listas de bounds vazias neste corpus; isso limita este caminho específico de vinculação geométrica, sem provar que nenhuma outra API Android possa fornecê-la.

## Candidato recomendado para discutir, ainda não aprovado

**EPUB:** Readium Kotlin como candidato de navegação/conteúdo, preservando ordem semântica e localizadores; falta executar sua extração real nos mesmos arquivos no Android. A extração Python apenas investiga o conteúdo.

**PDF:** PDF.js é candidato provisório para extração com geometria e diagnóstico, porque permite investigar correções com vínculo aos trechos. O experimento não escolhe uma stack web nem valida seu uso em WebView/worker Android. O caminho nativo API 35+ funciona no aparelho atual, mas os erros de ordem e os bounds vazios deste ensaio não o qualificam como solução geral. Não elevar a versão mínima Android do produto por implicação.

Suporte inicial proposto: narrativa textual simples, com falhas/limitações explícitas; layouts difíceis sinalizados para revisão, sem prometer suporte universal. Não foi validado detector capaz de identificar todos os casos difíceis. Também não foi validado um editor manual para corrigir livros. O comportamento ao detectar problema é decisão pendente, não funcionalidade entregue.

## Pendências antes da decisão de arquitetura

- Aceite humano dos limites, início da narrativa, notas, cabeçalhos/rodapés, hifens ambíguos e páginas/arquivos não narráveis.
- Executar Readium EPUB e o caminho PDF escolhido num app Android, com os mesmos hashes e referências. PDF.js só foi executado no Windows; PdfRenderer foi executado no telefone como shell.
- Integrar importação, navegação, localizadores e TTS; verificar retomada audível, capítulo/página, tela apagada e comportamento de falhas.
- Medir processamento completo, memória, latência e arquivos maiores no conjunto integrado; S24 FE não comprova Android de 4 GB. Tempos brutos em `metrics.json` têm escopos diferentes e não são um ranking de desempenho.
- Corpus atual tem uma obra real e casos artificiais escolhidos para expor limites. Não mede generalização para toda a biblioteca; EPUB de layout fixo, fontes sem mapeamento, PDFs rotacionados, notas complexas, arquivos enormes e proteção de conteúdo permanecem fora da evidência.

## Reproduzir

Requer Python com `reportlab`, `beautifulsoup4` e parser XML disponível; Node 24; JDK 17; Android SDK 36/Build Tools 36 e ADB. Dependências são deste ensaio descartável. Não adicionar ao app de produção.

No diretório desta pasta:

```powershell
npm ci
python corpus.py C:/caminho/Livros/dom-casmurro.epub
node extract-pdf.mjs local/casos-controlados.pdf local/pdfjs-cases.json
node extract-pdf.mjs C:/caminho/Livros/dom-casmurro.pdf local/pdfjs-dom.json
```

Compilar `Extract.java` com `javac -encoding UTF-8 -source 17 -target 17 -cp <SDK>/platforms/android-36/android.jar -d build Extract.java`, converter com `<SDK>/build-tools/36.0.0/d8.bat --lib <android.jar> --min-api 35 --output build build/Extract.class`. Conferir o aparelho em `adb devices` antes de copiar e executar:

```powershell
adb push build/classes.dex /data/local/tmp/voxlibris-extract.dex
adb push local/casos-controlados.pdf /data/local/tmp/voxlibris-casos.pdf
adb push C:/caminho/Livros/dom-casmurro.pdf /data/local/tmp/voxlibris-dom.pdf
adb shell 'CLASSPATH=/data/local/tmp/voxlibris-extract.dex app_process /system/bin Extract /data/local/tmp/voxlibris-casos.pdf /data/local/tmp/voxlibris-casos-native.json'
adb shell 'CLASSPATH=/data/local/tmp/voxlibris-extract.dex app_process /system/bin Extract /data/local/tmp/voxlibris-dom.pdf /data/local/tmp/voxlibris-dom-native.json'
adb pull /data/local/tmp/voxlibris-casos-native.json local/native-cases.json
adb pull /data/local/tmp/voxlibris-dom-native.json local/native-dom.json
python build_review.py C:/caminho/Livros
```

Os scripts do corpus são específicos deste experimento, sem tratamento completo de entradas não confiáveis. Não usar como importador de produção.

## Fontes primárias consultadas

- [EPUB 3.3 — spine](https://www.w3.org/TR/epub-33/#sec-spine-elem): ordem da publicação distinta da ordem física do ZIP.
- [Readium Kotlin 3.4.0 — extração de conteúdo](https://readium.org/kotlin-toolkit/3.4.0/guides/content/): ContentService, iteração e localizadores; recurso descrito como experimental/incompleto e extração integral cara. Documentação não substitui ensaio.
- [PDF.js — API](https://mozilla.github.io/pdf.js/api/draft/api.js.html): itens textuais e geometria; versão concreta instalada e integridade em `package-lock.json`.
- [Android PdfRenderer.Page](https://developer.android.com/reference/android/graphics/pdf/PdfRenderer.Page#getTextContents()): getTextContents desde API 35. A execução concreta desta branch foi em API 36.

Sem PR, merge, mudanças de produção ou decisão arquitetural definitiva. O ticket fica aberto enquanto a conversa de aceite e o registro da decisão não terminarem.
