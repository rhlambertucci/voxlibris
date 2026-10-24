# Leitor Android integrado — protótipo descartável

Pergunta: [Validar leitor Android integrado com destaque e retomada compartilhada](https://github.com/rhlambertucci/voxlibris/issues/16).

Este aplicativo independente existe para experimentar as integrações no S24 FE físico. Não é o aplicativo de produção. Não integrar a branch, não abrir PR. O parecer do leitor e o encerramento do ticket não são presumidos pelo sucesso de compilação ou pelos registros automáticos.

## Executar nesta bancada

```powershell
python prototypes/reader-integration/lab.py prepare
python prototypes/reader-integration/lab.py build
python prototypes/reader-integration/lab.py install
python prototypes/reader-integration/probe.py status
```

Pré-requisitos já disponíveis na máquina do ensaio: Python 3, JDK 17, SDK e Sherpa 1.13.8/modelo Kokoro do experimento anterior em `%LOCALAPPDATA%/VoxLibris/android-experiment`. O script usa Gradle 8.14.1 portátil com SHA-256 conferido, AGP 8.10.1, Kotlin/Compose compiler 2.1.21 e compile SDK 36. Não altera PATH nem instala dependências no projeto de produção.

O script registra em `inputs.json` os hashes dos arquivos e dos principais insumos de voz. O pacote de voz de aproximadamente 401 MB é copiado uma vez para os arquivos externos privados deste aplicativo. Depois disso, o ensaio funciona sem computador e sem rede; o ADB serve para instalar e colher evidência.

O ajuste EPUB usa o multiplicador esperado pelo Readium (`tamanho / 16`); o PDF usa o tamanho em `sp`. Trocar apenas o número exibido na interface não seria evidência de refluxo: as capturas incluem a mudança efetiva da quebra de linhas.

Identidade própria: `org.voxlibris.readerlab`, rótulo **VoxLibris · Leitor ensaio**. Arquivos, pontos e cache são descartáveis e separados dos outros protótipos. O script de instalação não apaga os dados anteriores deste pacote.

## Fontes e corpus

- Readium Kotlin **3.1.2**, navegador `EpubNavigatorFragment` dentro de uma interface Compose. Versão fixada para este experimento; não é uma declaração sobre todas as versões, nem sobre os novos navegadores Compose.
- PDF.js **6.4.299**: módulos locais, Web Worker e `getTextContent()` executados em WebView no Android. Nenhum serviço de extração no computador participa da importação móvel.
- Media3 **1.7.1**: ExoPlayer, posição da mídia e time-stretch no player.
- Sherpa-ONNX **1.13.8**, Kokoro FP32/CPU, `pm_alex`/43 e `pt-br`, síntese canônica `speed=1.0`.
- Codificador Opus e muxer Ogg reais do Android: 32 kbps mono, normalização por segmento RMS −23 dBFS/pico −1 dBFS. Esta etapa requer API 29 no ensaio; isso não fixa a versão mínima do produto.

O corpus PDF e os livros reais são copiados da bancada anterior em `C:/Vibe_Coding/VoxLibris-extraction/prototypes/text-extraction` e `C:/Vibe_Coding/VoxLibris/Livros`. PDF.js vem do `node_modules/pdfjs-dist` daquela bancada. Esses caminhos locais são explícitos em `lab.py`; uma reprodução em outra máquina deve fornecê-los ou ajustar os caminhos para suas cópias dos mesmos insumos e conferir os hashes. Livros, modelos, binários e módulos PDF.js não são versionados nesta branch.

Referência anterior: [corpus e limites de extração](https://github.com/rhlambertucci/voxlibris/tree/be51d717d080282ffc069013b4eb61ca4c8dcd2d/prototypes/text-extraction). `lab.py` gera adicionalmente **A carta**, EPUB autoral válido e determinístico: ordem física contrária ao spine, créditos, dois capítulos, notas, abreviações, diálogo, frases repetidas e frases/palavras atravessando nós inline.

## O que observar

1. Abrir **A carta** sem áudio; usar Sumário, A−/A+ e Papel/Noturno. Sair e reabrir. Créditos e notas continuam acessíveis.
2. Escolher uma sentença e **Preparar trecho**. O preparo sintetiza até 16 sentenças narráveis a partir do ponto e grava Opus com agrupamento de páginas Ogg no aparelho. Para antes de uma página problemática. Este ensaio curto não implementa o preparo de um livro inteiro.
3. Ouvir em **Acompanhar**. Mudar de 1× para 1,15×, 1,5× e 2× durante a mesma reprodução. Conferir frase audível e realce, inclusive nas repetições.
4. Alternar Texto, Áudio e Acompanhar; navegar manualmente, pausar e retomar. O ponto pertence ao arquivo, não ao modo. Um trecho sem áudio preparado informa essa condição.
5. Abrir **PDF de casos**. Todas as seis páginas devem continuar representadas. Conferir texto simples, notas sob demanda, hífens ambíguos, colunas, ordem invertida e página sem texto. Avisos heurísticos não comprovam detecção universal.
6. Abrir os arquivos reais de Dom Casmurro e conferir o mesmo fluxo. No EPUB real, a seleção de narrativa é uma configuração explícita deste corpus; não é um classificador de início de qualquer livro.

## Evidência e contratos do ensaio

O aplicativo grava em seu diretório privado:

- `book-<hash>.json`: texto-fonte retornado pelo extrator, blocos, mapa de caracteres normalizados para offsets UTF-16 da fonte, sentenças, localizadores e referências a itens/páginas de PDF.
- `pdf-raw-<hash>.json`: todas as páginas e itens originais retornados por PDF.js com geometria.
- `audio/<hash>/segments.json`: identidade dos insumos, texto e intervalos de cada sentença, arquivo Opus, hash, duração e início na linha de mídia base.
- `points/<hash>.json`: único ponto do arquivo, com localizador textual, sentença e deslocamento dentro do segmento canônico. Persistência de bancada em JSON, sem impor um esquema de produção.
- `events.jsonl`, `state.json`, `audit.json`: eventos, estado e conferência de texto no DOM do Readium. `sample.app_pss_kb` mede o processo do app; não somar ou confundir com a memória dos renderizadores WebView.

A posição vem de `currentMediaItemIndex` e `currentPosition` do ExoPlayer. O tempo de mídia base é a soma das durações anteriores mais a posição no segmento; não se divide tempo de parede pela última velocidade selecionada. `onAudioUnderrun` é registrado separadamente. A duração é lida do arquivo Opus produzido, preservando a base realmente reproduzida.

Leitura manual usa `firstVisibleElementLocator()` e contexto textual. Quando não há correspondência inequívoca, o localizador visual é salvo e o ensaio solicita escolher uma sentença; não inventa um ponto audível.

Notas EPUB usam o contexto de nota fornecido pelo Readium, em diálogo sob demanda. O toque é uma excursão auxiliar: não substitui a sentença/posição de mídia guardada. A narração pausa e o retorno não a reinicia sozinho. No PDF, as notas identificadas pelo ensaio permanecem visíveis em blocos fora da narração.

### Experimento de armazenamento

O pedido de 32 kbps ao codificador não garante um arquivo final de 32 kbps. Nas 21 sentenças de **A carta**, 47,337 s de base:

- Muxer Ogg nativo, com muitas páginas pequenas: 241.963 bytes, **40,892 kbps** incluindo contêiner.
- Reempacotamento WebM nativo: aumentou o tamanho dos arquivos curtos; alternativa não selecionada para a bancada.
- Agrupamento de páginas Ogg no próprio Android: 178.999 bytes, **30,251 kbps**, sem reencodificação. Verificação independente com ffprobe/ffmpeg confirmou os mesmos pacotes, PCM decodificado e duração em **21/21** segmentos.

`OggLab.kt` é um experimento restrito às páginas completas produzidas por este codificador, não um muxer geral pronto para produção. Preserva cabeçalhos, pre-skip e granule final; recalcula sequência e CRC. A futura implementação deve usar empacotamento eficiente e validado; o tamanho de um livro longo não foi medido aqui.

O preparo final aplica esse agrupamento automaticamente. Para comparar ou repetir o empacotamento de um cache anterior, a bancada pode executar:

```powershell
python prototypes/reader-integration/probe.py command compact
```

Os arquivos originais são preservados. O manifesto passa a apontar para os compactados, com hashes/durações atualizados. O comando comparativo `remux` destina-se a uma execução sobre o cache Ogg original; não usar sobre o próprio resultado WebM.

```powershell
python prototypes/reader-integration/probe.py capture nome-do-cenario
python prototypes/reader-integration/probe.py command audit
```

As capturas vão para `local/`, ignorada pelo Git. Somente evidências selecionadas e revisadas são publicadas em `evidence/`.

## Limites que o protótipo não elimina

Não há OCR, promessa de extração universal, destaque por palavra, aparelho físico de 4 GB, estimativa de autonomia, classificação universal de notas/cabeçalhos ou validação de todos os formatos EPUB. As heurísticas PDF são conservadoras e explicitadas no código. O serviço de segundo plano e o preparo longo foram investigados anteriormente; este aplicativo de bancada mantém o player na Activity e não substitui aquela validação nem entrega o serviço final.

O relatório de resultados deve distinguir compilação, medições físicas, inspeção visual e parecer humano. Nenhum campo de aprovação é preenchido pelo agente.

## Documentação primária consultada

- [Readium 3.1.2: início](https://github.com/readium/kotlin-toolkit/blob/3.1.2/docs/guides/getting-started.md), [navegação](https://github.com/readium/kotlin-toolkit/blob/3.1.2/docs/guides/navigator/navigator.md) e [Content API](https://github.com/readium/kotlin-toolkit/blob/3.1.2/docs/guides/content.md).
- [Media3: integração do ExoPlayer](https://developer.android.com/media/media3/exoplayer/hello-world).
- [PDF.js: getTextContent](https://mozilla.github.io/pdf.js/api/draft/module-pdfjsLib-PDFPageProxy.html).
- [Android MediaMuxer: formatos de saída](https://developer.android.com/reference/android/media/MediaMuxer).
- [RFC 3533: páginas Ogg](https://www.rfc-editor.org/rfc/rfc3533) e [RFC 7845: encapsulamento Opus](https://www.rfc-editor.org/rfc/rfc7845).
