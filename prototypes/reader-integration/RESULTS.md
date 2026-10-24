# Resultado — leitor Android integrado

**Conclusão da descoberta:** Readium Kotlin para EPUB e PDF.js para extração PDF são escolhas suficientes para seguir à especificação, **dentro dos limites já aprovados**, com adaptação explícita de ponto, normalização, notas e áudio. Não foi necessário substituir esses candidatos. O leitor confirmou: **“Está confortável e funciona como esperado”** após experimentar o APK no S24 FE.

Protótipo descartável; nenhuma implementação de produção, PR ou merge. O parecer aprova o comportamento ensaiado. O encerramento formal da issue permanece pendente de autorização específica.

## Execução física

- Galaxy S24 FE **SM-S721B**, Android/API **36**.
- Readium **3.1.2**, PDF.js **6.4.299**, Media3 **1.7.1**, Sherpa-ONNX **1.13.8**, Kokoro FP32/CPU, Alex/43, síntese canônica **1,0×**.
- APK final **0.3-discardable-reader**, SHA-256 `fa6bd846e5733a0c6ad9ac9bf03b014a9263792e4688442060f5d6fbbfff6709`.
- Instalação, extração, síntese, codificação, compactação do contêiner e reprodução executadas no aparelho. O computador instalou o APK, coletou evidências e realizou a verificação independente dos arquivos.

## Integrações que funcionaram

**EPUB real e controlado.** O Readium abriu Dom Casmurro, com **1.943 blocos e 4.984 sentenças** no Content API deste ensaio, iniciando no recurso narrativo configurado. O EPUB autoral A carta preservou spine, créditos, dois capítulos e acesso à nota. Leitura sem áudio, sumário, fonte, Papel/Noturno e navegação foram exercitados. O refluxo visível mudou as quebras de linha e preservou a sentença selecionada.

**Destaque e rastreabilidade.** Arquivo por SHA-256 → recurso/item de PDF → bloco original → mapa de offsets UTF-16 → sentença → Locator/intervalo de mídia. A sentença com `extraor<span>dinária</span>` e outras com ênfase entre nós foram renderizadas e destacadas. Duas ocorrências de “A janela estava aberta.” receberam alvos distintos pelo contexto. Abreviações Sr./Dr., diálogo e referência de nota constam no corpus; a naturalidade foi submetida ao leitor, não deduzida dos localizadores.

**Ponto compartilhado.** Texto, Áudio e Acompanhar usam o mesmo ponto por arquivo. No teste controlado após pausar e encerrar o processo, a **sentença 20 e o deslocamento de 422 ms** foram restaurados sem mudança. A segunda ocorrência repetida também permaneceu selecionada após mudar fonte e reiniciar. No PDF, navegação por toque/rolagem foi registrada e o ponto da página sem texto reapareceu após um novo processo. Os ids numéricos citados aqui são internos à amostra, não uma identidade editorial de produção.

**Notas sob demanda.** A nota EPUB abriu pelo vínculo real do Readium. Abrir, fechar e retornar preservou a **sentença 13** nos três estados. A narração pausa e só volta por ação do leitor. O texto da nota não entrou na fila de áudio. O marcador numérico da referência permanece no texto sintetizado desta amostra; sua remoção exige um mapa de normalização que preserve o vínculo com o original.

**PDF extraído no Android.** PDF.js executou em WebView/Worker local, sem extrator desktop na importação. O PDF real manteve **177/177 páginas** e coincidiu com a extração PDF.js anterior em **177/177** comparações de texto com espaços normalizados. Isso é concordância entre duas execuções, **não uma referência editorial independente para o livro inteiro**. Uma página real, **85**, recebeu aviso conservador de possível problema de ordem e requer conferência; não foi declarada incorreta sem inspeção editorial.

**Falhas do corpus PDF preservadas.** As seis páginas controladas continuam acessíveis. Colunas intercaladas e ordem invertida receberam aviso e ficaram fora da narração automática; o preparo para antes de uma página problemática, sem saltar silenciosamente para o conteúdo seguinte. A página sem texto informa a ausência e a falta de OCR. Notas e cabeçalhos identificados continuam visíveis. Hífens ambíguos foram preservados, inclusive `guarda- chuva`; não houve união indiscriminada.

**Opus/Media3 reais.** Foram preparados **21 segmentos EPUB (47,337 s)** e **6 PDF (10,540 s)**, com áudio canônico único e posição baseada em `currentMediaItemIndex/currentPosition`. Mudanças entre 1×, 1,15×, 1,5× e 2× e transição de capítulo foram exercitadas no player. A sentença é acompanhada pela posição da mídia, sem dividir um relógio global pela velocidade atual. Houve **zero eventos de underrun e zero erros do player** nos ensaios curtos registrados. Esses resultados não equivalem ao ensaio anterior de 30 minutos em PCM, nem a uma nova validação longa em Opus.

## Achado de armazenamento e alternativa validada

O muxer Ogg nativo produziu muitas páginas pequenas: **241.963 bytes / 47,337 s = 40,892 kbps** incluindo contêiner, apesar de pedir 32 kbps ao codificador. Reempacotar cada trecho curto em WebM nativo aumentou ainda mais o tamanho; essa alternativa não foi selecionada.

O experimento de agrupamento de páginas Ogg, executado no Android, manteve os pacotes Opus e reduziu o conjunto para **178.999 bytes = 30,251 kbps**. A verificação independente confirmou **pacotes, PCM decodificado e durações idênticos em 21/21 segmentos EPUB**. A integração final do preparo também gerou Ogg agrupado para o PDF: **40.004 bytes / 10,540 s = 30,364 kbps**, com igualdade em **6/6 segmentos**. O Media3 reproduziu os arquivos agrupados com time-stretch e destaque.

O codificador permanece configurado em Opus 32 kbps; o bitrate observado é variável. Não se alterou voz nem velocidade para obter a redução. Para a futura implementação, é necessário empacotamento eficiente e validado. **Não transportar o muxer ingênuo nem tratar `OggLab.kt` como biblioteca geral pronta para produção.** O tamanho de um livro longo não foi medido nesta descoberta.

## Memória e limites

- Pico instrumentado do **processo principal**, considerando as diferentes rodadas: **807.555 KiB ≈ 789 MiB**.
- Soma observada de app + renderizador(es) WebView em uma janela específica de preparo: **728.796 KiB ≈ 712 MiB**, com amostras e identificação dos processos em `evidence/combined-preparation-memory.json`.
- Essas duas medidas vêm de janelas diferentes. **712 MiB não é um teto global do conjunto:** não houve amostragem conjunta em todos os picos do processo principal. Os dados confirmam a integração no S24 FE; não aprovam o alvo de 4 GB.

Não foram demonstrados nesta rodada: aparelho físico de 4 GB, autonomia/energia, livro inteiro preparado, longa reprodução Opus, serviço final de segundo plano, cobertura universal de PDF, classificação universal de notas/cabeçalhos, todos os EPUBs ou novos navegadores Compose do Readium. O player desta bancada vive na Activity; os ensaios anteriores de serviço/PCM não foram reapresentados como prova desse APK.

## Evidências reproduzíveis

Ver [README](README.md) para instalação, corpus, versões e protocolo. Os livros/modelos ficam fora do Git; hashes em `inputs.json`. O corpus controlado de extração remete ao experimento anterior; A carta é gerado deterministicamente por `lab.py`.

- [Resumo e parecer humano](evidence/summary.json).
- [Origem e sentenças EPUB](evidence/epub-controlled-source.json) e [PDF](evidence/pdf-controlled-source.json); [itens PDF originais](evidence/pdf-controlled-raw.json).
- [Manifesto de áudio EPUB](evidence/epub-audio-manifest.json) e [PDF](evidence/pdf-audio-manifest.json), com intervalos, identidades, hashes, duração e início base.
- [Comparação de contêiner EPUB](evidence/container-check.json) e [verificação final PDF](evidence/container-verification.json). Reproduzir no arquivo atual preparado com `python prototypes/reader-integration/verify_container.py`; requer ffmpeg/ffprobe.
- [Retomada controlada](evidence/exact-recovery.json) e [nota sob demanda](evidence/note-check.json).
- [Comparações das 177 páginas reais](evidence/pdf-dom-comparison.json), [eventos brutos](evidence/events.jsonl) e capturas em `evidence/`.

As falhas de integração do próprio protótipo encontradas na bancada — restauração sobrescrita por eventos iniciais, unidade incorreta de fonte, limpeza da API PDF e corrida ao abrir nota — foram corrigidas e seus cenários repetidos. Os eventos anteriores permanecem no registro; não foram apagados para fabricar um resultado limpo.

Uma chamada automatizada de modo sofreu conversão ASCII no terminal (`?udio`) e não é prova do modo Áudio. A alternância válida pela interface integra o parecer humano; comandos ASCII restantes e arquivos coletados em UTF-8 são identificados separadamente.

## Encaminhamento

Manter Readium/PDF.js como candidatos confirmados por este ensaio delimitado, levando à especificação os contratos textuais, a política de falhas, o empacotamento eficiente e os limites acima. O parecer positivo do leitor está registrado; aguarda-se somente autorização formal para encerrar esta descoberta e acrescentar seu ponteiro ao mapa. Não surgiram novas decisões de produto que precisem de outro ticket nesta sessão.
