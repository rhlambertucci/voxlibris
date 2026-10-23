# Vozes locais em português brasileiro no Android

Data da consulta: **23 de outubro de 2026**. Pesquisa para [Investigar vozes locais em português brasileiro para Android com 4 GB](https://github.com/rhlambertucci/voxlibris/issues/2), no [Mapa de decisões — VoxLibris para Android](https://github.com/rhlambertucci/voxlibris/issues/1).

## Resposta à pergunta

Há candidatos abertos para síntese integralmente local, mas **nenhuma evidência consultada comprova simultaneamente narração literária aprovada pelo usuário, operação sustentada no S24 FE e funcionamento em aparelhos com 4 GB**. A shortlist é um conjunto para comparação, não uma escolha de arquitetura ou voz:

| Candidato | Português e escolha de voz | Caminho Android identificado | Situação para o experimento |
| --- | --- | --- | --- |
| **Kokoro 82M v1.0** | Explicitamente pt-BR: `pf_dora`, `pm_alex`, `pm_santa` [K1] | sherpa-onnx/ONNX Runtime; alternativa recente LiteRT-LM Omni [K4, L1] | Comparar as três vozes e preservar a identificação do runtime. Há diferenças de frontend, quantização e controle de velocidade. |
| **Piper/VITS** | Explicitamente pt-BR: Cadu, Faber, Edresson e Jeff, um locutor por modelo [P1–P5] | sherpa-onnx tem documentação, código Kotlin e APKs de motores Android [P6] | Candidato com artefatos pequenos e integração documentada; naturalidade e desempenho móvel continuam pendentes. |
| **Supertonic 3, com Supertonic 2 como controle opcional** | Documenta `pt`, sem garantia explícita de variante brasileira; dez estilos M1–M5/F1–F5 [S1, S3] | sherpa-onnx oferece conversão INT8, Kotlin e APK; há wrappers comunitários [S4] | Incluir se o usuário aceitar ouvir português ainda não validado como brasileiro. O upstream original está arquivado. |
| **Pocket TTS, variante portuguesa de seis camadas** | Documenta português genérico; voz Rafael e outras referências, sem garantia de sotaque pt-BR [T1, T2] | Motor comunitário Android com pacote português, explicitamente experimental [T4] | Candidato exploratório atual; verificar sotaque, variedade de vozes, velocidade e maturidade. Não confundir com variantes pequenas exclusivas de inglês. |

Piper e Kokoro fornecem a evidência documental mais direta de **pt-BR** nesta seleção. Supertonic e Pocket não devem ser apresentados como pt-BR comprovado apenas por aceitarem texto português. Uma voz rotulada brasileira também não comprova pronúncia literária, ausência de omissões ou naturalidade aceitável.

## Método e limites da evidência

- **D — documentação/código:** capacidade declarada ou caminho existente em fonte primária. Não equivale a teste realizado nesta pesquisa.
- **M — medição publicada:** resultado apresentado pelo produtor do artefato, com o contexto disponível. Não reproduzido aqui e não necessariamente independente.
- **I — inferência/proposta:** consequência técnica ou protocolo a validar. Não é resultado experimental.

Foram consultados os repositórios dos autores e mantenedores, arquivos de configuração, licenças, metadados de arquivos no Hugging Face, assets de releases via GitHub API/`gh` e documentação Android/ONNX Runtime. As Issues foram lidas via `gh`. As instruções locais foram lidas na cópia principal, somente para consulta. Nenhum modelo foi baixado, instalado, executado ou ouvido; nenhuma medição própria foi feita. Demos e textos promocionais não foram usados como aprovação auditiva.

O recorte é síntese de texto já extraído de EPUB/PDF, sem OCR, depois do download dos recursos. Tela apagada, retomada e Bluetooth são critérios do futuro ensaio integrado, não propriedades que o checkpoint sozinho possa garantir. Biblioteca e recomendações não são objeto desta investigação.

## Modelos, runtimes e controles

### Kokoro 82M

**D:** o checkpoint original v1.0 tem 82 milhões de parâmetros, foi publicado em 27/01/2025 e tem pesos Apache-2.0 [K2]. O catálogo brasileiro usa `lang_code='p'` e frontend eSpeak NG `pt-br` [K1]. A biblioteca Python original permite `voice` e `speed`; serve como referência no computador, sem demonstrar integração Android [K3].

**D — trechos:** o catálogo sugere aproximadamente 100–200 tokens e alerta para resultados piores em entradas muito curtas ou acima de 400 tokens [K1]. Não são palavras. Na revisão Python consultada, o caminho não inglês agrupa sentenças mirando 400 caracteres, mas uma sentença longa pode ultrapassar esse alvo; o código ainda corta a sequência fonêmica acima de 510 posições. Portanto, mandar um capítulo ou parágrafo longo sem conferir a segmentação pode perder conteúdo [K3]. O experimento deve comparar o texto integral com o áudio, especialmente nos finais dos trechos.

**D — sherpa-onnx:** há API Kotlin, fonte Android e parâmetros de locutor e velocidade. O código da release v1.13.8 expõe `kokoro.lang`, incluindo `pt`, e override de idioma na geração [K4]. Entretanto, a página de modelos Kokoro ainda avisa que o pacote demonstrado só tem suporte adicionado para inglês/chinês [K5]. Isso é uma divergência entre exemplo/documentação e capacidade do código, não prova de impossibilidade nem de pt-BR pronto. Testar configuração brasileira, dados eSpeak, IDs reais das vozes e normalização; não usar o APK padrão configurado com `eng` como teste de português. O frontend e o pacote de conversão precisam corresponder à versão do runtime.

**D — ONNX Runtime direto:** possui pacote Android e APIs Java/C/C++; isso executa grafos, mas não entrega sozinho tokenização, fonemização, catálogo de vozes, fila de áudio ou serviço de leitura [R1]. A biblioteca `kokoro-onnx` é uma referência Python MIT, não um SDK Android pronto [K6].

**D — LiteRT-LM Omni:** o upstream Google classifica Omni como esforço **experimental**, fornece exemplo Kokoro e build Android ARM64 [L1]. O código tem frontend português [L3]. O contrato `Text2SpeechSessionConfig` consultado expõe idioma, voz e configuração de trechos, sem campo de velocidade [L2]. Logo, embora o Kokoro original tenha `speed`, o atendimento desse requisito nessa rota exigiria validar outro controle ou mudança de velocidade no player. Não se presume suporte só pelo nome do modelo.

**M — conversão LiteRT:** o produtor relata, para parágrafo inglês de 18,3 s, voz `af_heart`, quatro threads, uma execução de aquecimento e média de três: Galaxy S26 GPU FP16, RTF 0,12 e VmHWM 340–360 MB; Pixel 10 Pro GPU FP16, RTF 0,50 e 400–505 MB. A variante CPU usa aproximadamente 915–945 MB nesses aparelhos. São dados publicados, sem reprodução aqui; não são medições em pt-BR, S24 FE, aparelhos de 4 GB ou leitura de uma hora. A mesma ficha relata WER português de 0,80% usando transcrição Whisper; isso mede fidelidade via ASR, não naturalidade. Registra limite de cerca de 124 fonemas por execução e problemas de números grandes em português [L4]. Essas limitações precisam entrar no corpus.

### Piper/VITS

**D:** os quatro modelos do catálogo `rhasspy/piper-voices` são brasileiros e têm um locutor cada. Escolher voz significa trocar de modelo; não há quatro locutores dentro de um único checkpoint. Cadu, Faber e Jeff usam 22.050 Hz; Edresson usa 16.000 Hz [P1–P5]. `low` e `medium` são nomes do catálogo, não notas dadas pelo usuário.

**D — Android:** a página sherpa para Cadu publica APKs v1.13.8, inclusive ARM64, fonte do motor e exemplos de geração com `sid` e `speed`. O pacote exige modelo convertido, `tokens.txt` e `espeak-ng-data` [P6]. Isso constitui um caminho de integração mais concreto do que apenas um notebook. A mesma família dispõe de geração por sentenças/callback; ainda é necessário limitar texto e buffers na aplicação [R2].

**D — manutenção:** o Piper mantido pela Open Home Foundation é `OHF-Voice/piper1-gpl`; a release consultada é v1.8.0, publicada em 04/09/2026. O repositório antigo `rhasspy/piper` encaminha o desenvolvimento para esse projeto [P7]. Executar modelos Piper através de sherpa não significa automaticamente incorporar todo o código do motor Piper GPL; é preciso inventariar os componentes efetivamente distribuídos.

**I:** os arquivos menores tornam Piper um comparador útil para o orçamento de recursos. Não permitem concluir que a memória será 63 MB, que funcionará em qualquer celular de 4 GB ou que a voz será agradável durante um romance.

### Supertonic 3 e 2

**D:** Supertonic 3 declara 99M parâmetros, 31 idiomas, incluindo `pt`, síntese local via ONNX e dez estilos; Supertonic 2 declara cinco idiomas e é alternativa anterior [S1–S3]. Não há designação explícita pt-BR nas fontes consultadas. Os estilos podem mudar o timbre, mas não estabelecem dez sotaques brasileiros.

**D:** a documentação Python registra `speed`, número de passos, tamanho máximo do trecho e silêncio entre trechos. O padrão documentado é 300 caracteres por trecho; passos e velocidade devem ser fixados no comparativo [S3]. O sherpa oferece pacote INT8 do Supertonic 3, saída 24 kHz, dez locutores, seleção `pt`, exemplos Kotlin e APK Android [S4, S5].

**D — manutenção:** o antigo endereço `supertone-inc/supertonic` redireciona para `supertone-oss-archive/supertonic`. A consulta de 23/10/2026 confirmou `archived=true`; o README informa fim de desenvolvimento e suporte. Pesos foram preservados no namespace de arquivo [S1]. A existência de integração sherpa não altera esse estado do produtor original.

**M, fraca para esta decisão:** o upstream apresenta vídeo em modo avião no Boox Go 6 com RTF médio alegado de 0,3 [S1]. É demonstração publicada sem protocolo suficiente para transportar o número ao nosso corpus/aparelho. Não comprova naturalidade brasileira, memória, bateria ou continuidade longa. Não foi encontrada nas fontes consultadas medição completa de Supertonic 3 em literatura pt-BR num Android físico de 4 GB.

### Pocket TTS português

**D:** o projeto atual já documenta português; a informação antiga de que Pocket TTS só fala inglês está desatualizada. A configuração portuguesa regular tem seis camadas; a variante `portuguese_24l` é maior e descrita como preview. Os modelos de 18,2M/6,9M/1,9M anunciados em outubro são **ingleses**, não alternativas portuguesas pequenas [T1, T2].

**D:** há pesos sem clonagem de voz, não gated, além dos pesos com clonagem cujo acesso requer aceitação das condições upstream [T2, T3]. Um perfil VoxLibris sem login não impede um download público, mas não se deve converter a instalação em dependência de credencial para clonagem sem decidir isso explicitamente. Clonar voz não é requisito desta Issue.

**D:** `PocketTTS-Android-Engine` v0.5.4 é comunitário, MIT, ARM64 e explicitamente experimental; usa JNI/C++/ONNX Runtime e fornece pacote português. Sua validação física de 22/10/2026 registra inglês/alemão num NX809J com Android 16, não português em 4 GB [T4]. A voz Rafael é identificada como portuguesa; a atribuição do pacote a descreve sob CC BY 4.0, sem certificar variante brasileira [T5]. Outras vozes exigem examinar idioma e licença da referência, além de audição.

**D/I — velocidade:** não foi demonstrado neste levantamento um controle de duração que satisfaça o requisito no pacote Android. O serviço consultado não lê `request.speechRate` [T6]. O teste precisa verificar se mudar a velocidade no cliente efetivamente muda o áudio; uma alternativa a investigar é processamento no player, avaliando qualidade e consumo. Não considerar o requisito atendido pela existência de `TextToSpeech.setSpeechRate` na plataforma.

**M:** o README upstream anuncia aproximadamente seis vezes tempo real em MacBook Air M4 e início de áudio em cerca de 200 ms [T1]. Faltam condições comparáveis de português/Android; os números não entram como previsão para o celular. Não foi localizada medição sustentada de RAM e RTF português no alvo de 4 GB.

## Download, armazenamento e memória

**D:** tamanhos abaixo vêm de metadados de arquivos/releases, sem baixar pesos. **MB = 1.000.000 bytes**. São cargas de modelo, não tamanho final instalado do aplicativo. Configuração, frontend, runtime, APK, caches e espaço temporário de extração podem aumentar o total [K7, L5, P1, S5, T7].

| Artefato | Tamanho observado | Interpretação |
| --- | --- | --- |
| Kokoro original `kokoro-v1_0.pth` | 327.212.226 bytes | Aproximadamente 327,21 MB, mais vozes/configuração. Cada voz brasileira `.pt` tem aproximadamente 0,523 MB. |
| Kokoro ONNX FP32 / FP16 / quantized | 325.532.232 / 163.234.740 / 92.361.116 bytes | Aproximadamente 325,53 / 163,23 / 92,36 MB. Escolher exatamente o grafo; “Kokoro INT8” não identifica um único produto. |
| Kokoro LiteRT `kokoro_int8_gpu_fp16.litertlm` | 294.750.530 bytes | Aproximadamente 294,75 MB, incluindo frontend e vozes; runtime Android separado. Variante CPU/GPU `kokoro_int8_fp16` tem 294.783.298 bytes. |
| Piper Cadu / Faber / Edresson / Jeff, ONNX original | 62.950.044 / 63.201.294 / 63.104.526 / 62.950.044 bytes | Cerca de 63 MB por voz; quatro vozes somam cerca de 252 MB só em pesos. Configurações têm poucos KB. |
| Piper Cadu pacote sherpa FP32 / INT8 / FP16 | 67.207.562 / 21.135.464 / 35.904.411 bytes | Download `.tar.bz2`, já com recursos auxiliares; descompactado será diferente. Assets atualizados em 20/07/2026. Quantização requer nova audição. |
| Supertonic 3 original, quatro ONNX | Soma 398.075.273 bytes | Aproximadamente 398,08 MB, mais estilos e índices. Supertonic 2: soma 262.829.274 bytes, sem contar estilos. |
| Supertonic 3 sherpa INT8 | Pacote 128.774.318 bytes | Aproximadamente 128,77 MB compactados. Soma dos quatro ONNX descompactados: 144.508.203 bytes; estilos/índice/configuração separados. |
| Pocket português regular sem clonagem | Modelo 219.029.196 bytes | Aproximadamente 219,03 MB; tokenizer e embedding Rafael (~6,24 MB) adicionais. Não somar toda a árvore multilíngue do repositório como requisito. |
| Pocket Android v0.5.4 | APK 11.687.783; pacote português ZIP 207.503.964 bytes | Aproximadamente 11,69 + 207,50 MB de download. É conversão específica do wrapper; não intercambiável automaticamente com os pesos Python atuais. |

**I:** tamanho de arquivo não determina pico de RAM. Pesos podem ser mapeados, desquantizados, copiados para acelerador; ativações, vocoder, buffers, frontend, player e biblioteca consomem memória adicional. Os 4 GB são do aparelho inteiro, compartilhados com sistema e outros processos. A documentação Android trata explicitamente limites e eliminação de processos sob pressão [A1]. Não existe aqui orçamento de RAM móvel aprovado.

**I — áudio:** PCM mono de 24 kHz/16 bits exige 48.000 bytes/s, ou 172,8 MB por hora; float32 exige 345,6 MB/h, sem overhead. É cálculo do formato, não medição de motor. Portanto, teste de geração por trechos deve verificar retenção de áudio em RAM; não basta usar uma API chamada “streaming”. Streaming de texto, inferência por sentença e entrega incremental de PCM são capacidades distintas.

## Licenças separadas

Este inventário registra declarações dos titulares; não presume que a licença de um wrapper cubra todo o pacote. Preservar licenças, notices e atribuições do artefato efetivamente usado no futuro teste/distribuição.

| Componente | Código/runtime | Pesos, estilos e vozes | Ponto a conferir |
| --- | --- | --- | --- |
| Kokoro original | Código Apache-2.0 [K3] | Pesos Apache-2.0; vozes distribuídas no mesmo repositório do modelo [K2] | Não foi localizado contrato individual adicional para as três vozes. Isso não transforma uma voz pessoal adicionada depois em voz livre. |
| Kokoro ONNX | `kokoro-onnx` MIT; ONNX Runtime MIT [K6, R1] | Conversão mantém origem Kokoro Apache-2.0 [K7] | Caminhos com eSpeak NG também incluem componente GPL-3.0-or-later [R3]. “Pesos Apache” não significa stack inteira Apache. |
| Kokoro LiteRT | Runtime Apache-2.0 [L1] | Conversão declara herdar Apache-2.0 dos pesos [L4] | A ficha lista também léxicos de terceiros BSD/MIT/Apache; manter notices, sem resumir tudo como uma licença única. |
| Piper | Motor OHF atual GPL-3.0; motor antigo MIT; sherpa Apache-2.0 [P7, R2] | Repositório de vozes rotulado MIT. Cards de Cadu/Faber/Jeff declaram dataset CC0; Edresson declara dataset CC BY 4.0 [P1–P5] | O campo de dataset não é uma licença individual explícita de todos os direitos da voz/pesos. Preservar a atribuição específica de Edresson; conferir pacote e proveniência, não só o rótulo MIT da raiz. |
| Supertonic | Exemplos upstream MIT; sherpa Apache-2.0 [S1, R2] | Modelo OpenRAIL-M; estilos vêm no repositório do modelo [S2] | OpenRAIL-M contém restrições de uso e condições de redistribuição, diferentes de MIT/Apache. Não foram localizados termos individuais adicionais por estilo. |
| Pocket TTS | Código upstream e wrapper Android MIT [T1, T4] | Pesos CC BY 4.0; pacote Android atribui Rafael a CC BY 4.0 [T3, T5] | Catálogo de referências mistura CC0, CC BY e CC BY-NC; verificar a voz concreta. Pesos com clonagem também têm condições de acesso/uso declaradas upstream [T3]. |

A preferência por projetos abertos permite investigar essas opções, mas não torna todos os pesos equivalentes a código sob licença permissiva. A pesquisa não escolhe política de distribuição para o usuário.

## Alternativas fora do núcleo da shortlist

- **Chatterbox Multilingual V3 pt-BR:** existe hoje um finetune oficial explicitamente brasileiro, código/pesos MIT. O pack é descrito como 500M; só o T3 FP32 tem 2.143.990.296 bytes e o decoder safetensors tem 1.056.381.804 bytes, além de componentes compartilhados [C1]. É candidato de referência auditiva no computador, não evidência de uma solução confortável em Android de 4 GB. Não foi localizado caminho oficial validado nesse alvo. O Nano de 110M e o Turbo são anunciados como ingleses [C2].
- **MMS `mms-tts-por`:** português genérico, pesos CC BY-NC 4.0 e checkpoint de aproximadamente 145 MB; não oferece aqui catálogo pt-BR de múltiplas vozes verificadas. Pode servir como referência, sem satisfazer automaticamente escolha de voz e preferência por licença ampla [C3].
- **XTTS-v2:** documenta português e clonagem, mas pesos sob Coqui Public Model License, diferente da licença do código. Sem validação primária consultada em Android de 4 GB, não entra como candidato móvel prioritário [C4].
- **NeuTTS:** o README consultado lista inglês, espanhol, alemão e francês, conforme modelo; não foi localizado modelo português nessa família consultada [C5]. Não inferir suporte a partir da oferta comercial multilíngue da empresa.

## Protocolo de comparação auditiva no computador — proposto, não executado

1. **Congelar a experiência.** Registrar data, commit do runtime, revisão/hash dos pesos, voz, frontend/idioma, precisão, passos, velocidade de síntese e velocidade do player. Não comparar quantização e voz ao mesmo tempo sem identificar a mudança. Usar somente recursos locais depois do download.
2. **Corpus português próprio ou autorizado.** Preparar 15–20 excertos com cerca de 30–90 segundos cada: narração, diálogo com travessão, frases curtas, período longo, emoções discretas, nomes brasileiros, palavras estrangeiras, abreviaturas, números, datas e dinheiro. Incluir “avó/avô”, “pode/pôde”, “pôr/por”, “sábia/sabia/sabiá”, “R$ 1.234,56”, “1.000.000”, “23/10/2026”, “Sr.”, “Dra.”, “capítulo XIV”, reticências e aspas. Conservar texto e pontuação idênticos por candidato. Depois ouvir um trecho contínuo de 15–20 minutos para avaliar fadiga.
3. **Cobertura de vozes sem decidir pelo usuário.** Ouvir as três vozes Kokoro e as quatro Piper; fazer triagem dos dez estilos Supertonic; Pocket: Rafael e outras referências com licença/idioma documentados, se disponíveis. Não criar clonagem personalizada para preencher lacunas deste ensaio. Chatterbox pt-BR pode ser referência extra no computador, identificada separadamente.
4. **Comparação cega e nivelada.** Gerar arquivos com códigos aleatórios, manter chave de identificação, igualar volume percebido sem esconder defeitos e alternar ordem. Ouvir em fones e alto-falante. Repetir inicialmente em 1,0×; depois em velocidades úteis ao usuário, por exemplo 0,85×/1,25×/1,5×. Estes valores são propostas, não critérios já aprovados. Separar velocidade de síntese de aceleração do áudio pronto.
5. **Ficha por excerto/voz.** Usuário registra naturalidade, sotaque brasileiro, prosódia narrativa, inteligibilidade, timbre, esforço/fadiga e preferência; escala proposta de 1 a 5 com comentários e decisão “ouviria um livro?”. Marcar timestamps de palavras omitidas/repetidas, número errado, corte, mudança de voz, pausa artificial ou artefato. Usar transcrição automática apenas como auxiliar, com revisão humana.
6. **Não transferir aprovação entre runtimes.** Reouvir trechos gerados pela conversão final Android. Um resultado aprovado em PyTorch/FP32 no computador não aprova automaticamente ONNX INT8, frontend LiteRT ou pacotes comunitários. A decisão de voz e naturalidade é do usuário.

## Protocolo de desempenho e continuidade no Android — proposto, não executado

O S24 FE disponível e **ao menos um aparelho físico de 4 GB** são conjuntos separados de teste. Registrar modelo exato, RAM física (separar expansão virtual), SoC, Android/One UI, ABI, bateria, temperatura ambiente, espaço livre e demais apps ativos. Emulador, navegador desktop, computador ou limitar RAM no S24 FE não substituem esse segundo aparelho.

| Ensaio | Procedimento e dados a registrar | O que resolve |
| --- | --- | --- |
| Instalação independente | Instalar APK e baixar/importar recursos usando apenas o celular. Registrar bytes transferidos, espaço antes/depois, extração, versão e falha/interrupção de download. | Confirma que computador não é requisito de uso. ADB pode instrumentar depois, sem participar da síntese. |
| Offline real | Após baixar tudo, encerrar o processo, desligar Wi-Fi/dados, reiniciar e narrar texto nunca sintetizado. Para Bluetooth, reativar somente Bluetooth. Observar tentativas de rede com instrumentação disponível. | Distingue geração local de cache de áudio ou download tardio de voz/frontend. Modo avião isoladamente não prova ausência de tentativas. |
| Partida fria/quente | Separar primeira inicialização/cache GPU, reabertura com cache e motor já carregado. Fazer pelo menos cinco partidas frias e vinte trechos quentes por configuração. | Medir carga do motor, tempo até primeiro PCM, primeiro som audível, p50/p95 e falhas. |
| Trechos e integridade | Usar sentenças curtas, médias e longas; começar com 1–3 sentenças por requisição e ajustar ao limite real. Incluir frase sem pontuação e parágrafos >510 fonemas. Não enviar capítulo inteiro como teste inicial. | Detectar truncamento, omissão, prosódia quebrada, latência e crescimento de memória. Conservar posição original de cada trecho no livro. |
| Geração sustentada | Rodar 30–60 minutos por finalista em 1,0× e na maior velocidade desejada, sem carregador; repetir depois de aquecer e com uso normal de outros apps. | RTF por trecho, lacunas de áudio, cauda de latência, temperatura, throttling, estabilidade e consumo percentual/energia quando medível. |
| Recursos | Medir PSS/RSS, pico de memória nativa/Java e GPU quando disponível, CPU, threads, buffers e armazenamento temporário. Usar Android Studio/Perfetto/`dumpsys meminfo`, registrando método e limitações [A1]. | Verificar processo inteiro e pressão do sistema, não apenas tamanho do modelo ou heap Java. |
| Tela apagada | Bloquear tela durante geração e reprodução, incluindo pelo menos 30 minutos; testar economia de bateria padrão e comportamento do fabricante. | Síntese rápida em primeiro plano não comprova continuidade em segundo plano. |
| Retomada | Pausar, fechar/reabrir, trocar livro/voz/velocidade, terminar processo pelo sistema e reiniciar aparelho. Comparar posição textual e áudio antes/depois. | Registrar perda, repetição e desvio do ponto; critério de tolerância depende do usuário. |
| Bluetooth do carro | Com carro parado, conectar, usar controles convencionais, receber interrupção de áudio/chamada, desconectar/reconectar e apagar tela. | Conferir roteamento, foco de áudio e comportamento ao perder saída. Não pressupõe Android Auto. |

**Definição de métrica:** RTF = tempo de síntese / duração de áudio gerado. RTF <1 indica geração mais rápida que duração nominal, não ausência de pausas; reportar tempo de carga e fila separadamente. Se áudio gerado em velocidade nominal é reproduzido a 1,5×, o produtor precisa sustentar RTF <1/1,5 ≈0,67, com margem para variação. Se a própria síntese já encurta o áudio, usar a duração efetivamente gerada e não aplicar a correção duas vezes. São relações matemáticas, não resultados medidos.

**Portas de decisão propostas:** fidelidade textual sem cortes/omissões reproduzíveis; operação integralmente local; voz aprovada pelo usuário; velocidade efetiva funcionando; ausência de falhas, pausas indevidas e crescimento contínuo de memória na sessão longa. Limites aceitáveis de início, bateria, RAM, calor e eventual buffering ainda precisam ser definidos pelo usuário com resultados físicos. Não existe nesta pesquisa uma aprovação implícita de RTF, memória ou consumo.

A documentação Android oferece `MediaSessionService` e serviço de reprodução para continuar áudio com tela bloqueada e permitir controles externos [A2]. É evidência de mecanismo da plataforma, não escolha arquitetural deste relatório nem certificação de que um wrapper TTS já implementa todos os requisitos do VoxLibris.

## Pendências e confiança

**Confiança alta:** existência dos artefatos e tamanhos consultados, identificação explícita pt-BR de Kokoro/Piper/Chatterbox, distinção entre licenças, existência de exemplos/APKs e arquivamento do Supertonic. **Confiança moderada:** facilidade prática de reaproveitar cada integração, pois não houve build ou execução. **Sem comprovação:** naturalidade aprovada, desempenho sustentado no S24 FE/4 GB, sotaque brasileiro de Supertonic/Pocket, bateria e comportamento completo em segundo plano/Bluetooth.

Antes de escolher: realizar audição humana; executar protocolo nos dois perfis físicos; confirmar velocidade na rota LiteRT/Pocket; resolver a discrepância documental de Kokoro/sherpa na configuração testada; conservar proveniência/licenças dos pacotes concretos. Não há recomendação de contratar serviço, baixar modelos grandes ou adotar dependência nesta etapa.

**Pesquisa concluída; aguardando validação e autorização de encerramento.**

## Fontes primárias e revisões consultadas

Todos os links foram consultados em **23/10/2026**. Datas abaixo são de publicação/modificação quando verificadas; não são datas de teste realizado pelo VoxLibris. Links com SHA congelam a evidência. Páginas de documentação sem versão são identificadas como mutáveis.

- **K1:** [Hexgrad — catálogo de vozes e advertências](https://huggingface.co/hexgrad/Kokoro-82M/blob/f3ff3571791e39611d31c381e3a41a3af07b4987/VOICES.md). Revisão do modelo modificada em 10/04/2025.
- **K2:** [Hexgrad — ficha, release e licença dos pesos](https://huggingface.co/hexgrad/Kokoro-82M/blob/f3ff3571791e39611d31c381e3a41a3af07b4987/README.md).
- **K3:** [Código original — pipeline](https://github.com/hexgrad/kokoro/blob/dfb907a02bba8152ca444717ca5d78747ccb4bec/kokoro/pipeline.py) e [licença](https://github.com/hexgrad/kokoro/blob/dfb907a02bba8152ca444717ca5d78747ccb4bec/LICENSE). Commit de 06/08/2025.
- **K4:** sherpa-onnx [configuração Kokoro v1.13.8](https://github.com/k2-fsa/sherpa-onnx/blob/11afbd009a7f8c08f4bcf2fc1b265d0df4670fbf/sherpa-onnx/csrc/offline-tts-kokoro-model-config.h), [geração](https://github.com/k2-fsa/sherpa-onnx/blob/11afbd009a7f8c08f4bcf2fc1b265d0df4670fbf/sherpa-onnx/csrc/offline-tts-kokoro-impl.h) e [motor Android](https://github.com/k2-fsa/sherpa-onnx/tree/v1.13.8/android/SherpaOnnxTtsEngine). Release de 10/09/2026.
- **K5:** [sherpa — documentação dos modelos Kokoro](https://k2-fsa.github.io/sherpa/onnx/tts/pretrained_models/kokoro.html), página mutável, com advertência de inglês/chinês.
- **K6:** [Mantenedor de kokoro-onnx — código, uso e licença MIT](https://github.com/thewh1teagle/kokoro-onnx).
- **K7:** metadados primários [Kokoro original](https://huggingface.co/api/models/hexgrad/Kokoro-82M?blobs=true) e [conversão ONNX](https://huggingface.co/api/models/onnx-community/Kokoro-82M-v1.0-ONNX?blobs=true). Conversão na revisão `1939ad2a8e416c0acfeecc08a694d14ef25f2231`, modificada em 08/02/2025.
- **L1:** Google AI Edge — [Omni, classificação experimental e build Android](https://github.com/google-ai-edge/LiteRT-LM/blob/25016d6ef6496d35cec27167a862e5e1f1fdd79c/omni/README.md), commit de 23/10/2026.
- **L2:** [Contrato de sessão TTS LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM/blob/25016d6ef6496d35cec27167a862e5e1f1fdd79c/runtime/proto/text2speech_session_config.proto).
- **L3:** [Frontend português LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM/blob/25016d6ef6496d35cec27167a862e5e1f1fdd79c/omni/text2speech/kokoro/portuguese_g2p.h).
- **L4:** [Produtor da conversão LiteRT — ficha, medições e limitações](https://huggingface.co/litert-community/Kokoro-82M/blob/81e43a025bccabcbbd487f08bc3ebd65b5fc7295/README.md). Revisão modificada em 22/10/2026. Os benchmarks não fixam no texto um SHA exato do `omni_runner` medido.
- **L5:** [Metadados da conversão LiteRT](https://huggingface.co/api/models/litert-community/Kokoro-82M?blobs=true), revisão `81e43a025bccabcbbd487f08bc3ebd65b5fc7295`.
- **P1:** [Piper — catálogo, tamanhos e localidades](https://huggingface.co/rhasspy/piper-voices/blob/5041a7a49ae5b3a0f30e6837769eb03fdbb231bd/voices.json) e [rótulo de licença do repositório](https://huggingface.co/rhasspy/piper-voices/blob/5041a7a49ae5b3a0f30e6837769eb03fdbb231bd/README.md). Revisão modificada em 20/10/2026.
- **P2–P5:** cards individuais [Cadu](https://huggingface.co/rhasspy/piper-voices/blob/5041a7a49ae5b3a0f30e6837769eb03fdbb231bd/pt/pt_BR/cadu/medium/MODEL_CARD), [Faber](https://huggingface.co/rhasspy/piper-voices/blob/5041a7a49ae5b3a0f30e6837769eb03fdbb231bd/pt/pt_BR/faber/medium/MODEL_CARD), [Edresson](https://huggingface.co/rhasspy/piper-voices/blob/5041a7a49ae5b3a0f30e6837769eb03fdbb231bd/pt/pt_BR/edresson/low/MODEL_CARD), [Jeff](https://huggingface.co/rhasspy/piper-voices/blob/5041a7a49ae5b3a0f30e6837769eb03fdbb231bd/pt/pt_BR/jeff/medium/MODEL_CARD).
- **P6:** sherpa — [Cadu, APKs Android e APIs](https://k2-fsa.github.io/sherpa/onnx/tts/all/Portuguese/vits-piper-pt_BR-cadu-medium.html) e [Faber](https://k2-fsa.github.io/sherpa/onnx/tts/all/Portuguese/vits-piper-pt_BR-faber-medium.html), documentação mutável. [Metadados dos assets de modelos](https://api.github.com/repos/k2-fsa/sherpa-onnx/releases/tags/tts-models), consultados via `gh`; tamanhos de download usados na tabela.
- **P7:** [Piper OHF e licença](https://github.com/OHF-Voice/piper1-gpl), [release v1.8.0](https://github.com/OHF-Voice/piper1-gpl/releases/tag/v1.8.0), [repositório anterior](https://github.com/rhasspy/piper).
- **S1:** [Supertonic arquivado — capacidades e fim do suporte](https://github.com/supertone-oss-archive/supertonic/blob/1e9799e964ea4c0dad7cde993b65c3c813a7b373/README.md), commit de 09/09/2026; [estado na API GitHub](https://api.github.com/repos/supertone-oss-archive/supertonic).
- **S2:** [Supertonic 3 — licença OpenRAIL-M](https://huggingface.co/supertone-oss-archive/supertonic-3/blob/aafc6e32416a594460b32413efc49d7fe4ce6d46/LICENSE), [metadados v3](https://huggingface.co/api/models/supertone-oss-archive/supertonic-3?blobs=true) e [v2](https://huggingface.co/api/models/supertone-oss-archive/supertonic-2?blobs=true). Revisões de 08/09/2026.
- **S3:** [SDK Supertonic — vozes, velocidade, passos e trechos](https://github.com/supertone-oss-archive/supertonic-py/blob/main/docs/quickstart.md), documentação arquivada.
- **S4:** sherpa — [Supertonic 3 português, Kotlin, APKs e configuração](https://k2-fsa.github.io/sherpa/onnx/tts/all/Portuguese/supertonic-3-pt.html), documentação mutável.
- **S5:** [Metadados da conversão Supertonic 3 INT8 do mantenedor sherpa](https://huggingface.co/api/models/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11?blobs=true), revisão `cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4`, modificada em 13/05/2026.
- **T1:** Kyutai — [Pocket TTS, idiomas atuais, variantes e números desktop](https://github.com/kyutai-labs/pocket-tts/blob/44cb63eaa4144f32ff80863968515165a5554353/README.md), commit de 22/10/2026.
- **T2:** [Configuração portuguesa de seis camadas](https://github.com/kyutai-labs/pocket-tts/blob/44cb63eaa4144f32ff80863968515165a5554353/pocket_tts/config/portuguese.yaml).
- **T3:** [Pocket TTS sem clonagem e licença](https://huggingface.co/kyutai/pocket-tts-without-voice-cloning), [metadados sem clonagem](https://huggingface.co/api/models/kyutai/pocket-tts-without-voice-cloning?blobs=true) e [metadados/condições do modelo com clonagem](https://huggingface.co/api/models/kyutai/pocket-tts?blobs=true). Revisões consultadas: sem clonagem `a7056f505a4a8ca72d8b5fb1440071d6f1a35739`; com clonagem `db04f0e653473e5c7333c69686ac92b7460b0c1d`.
- **T4:** [Motor Android Pocket comunitário — estado e validação](https://github.com/The-unknown-Shadowman/PocketTTS-Android-Engine/blob/cc3463d722f60e3ab833240c95dc23b941e5aaf4/README.md), release [v0.5.4 de 22/10/2026](https://github.com/The-unknown-Shadowman/PocketTTS-Android-Engine/releases/tag/v0.5.4).
- **T5:** [Atribuição de vozes do pacote Android](https://github.com/The-unknown-Shadowman/PocketTTS-Android-Engine/blob/cc3463d722f60e3ab833240c95dc23b941e5aaf4/VOICE_ATTRIBUTION.md) e [licenças por origem no catálogo Kyutai](https://huggingface.co/kyutai/tts-voices/blob/main/README.md).
- **T6:** [Código do serviço Pocket Android consultado](https://github.com/The-unknown-Shadowman/PocketTTS-Android-Engine/blob/cc3463d722f60e3ab833240c95dc23b941e5aaf4/app/src/main/java/org/pockettts/android/engine/PocketTtsService.kt).
- **T7:** [Metadados dos assets Pocket Android v0.5.4](https://api.github.com/repos/The-unknown-Shadowman/PocketTTS-Android-Engine/releases/tags/v0.5.4), consultados via `gh`.
- **R1:** Microsoft — [ONNX Runtime Java/Android](https://onnxruntime.ai/docs/get-started/with-java.html) e [licença MIT](https://github.com/microsoft/onnxruntime/blob/main/LICENSE), páginas mutáveis.
- **R2:** sherpa — [API Kotlin TTS](https://github.com/k2-fsa/sherpa-onnx/blob/v1.13.8/sherpa-onnx/kotlin-api/Tts.kt) e [licença Apache-2.0](https://github.com/k2-fsa/sherpa-onnx/blob/v1.13.8/LICENSE).
- **R3:** [eSpeak NG — licença](https://github.com/espeak-ng/espeak-ng/blob/master/COPYING), página mutável.
- **C1:** Resemble AI — [finetune pt-BR, licença e arquivos](https://huggingface.co/ResembleAI/Chatterbox-Multilingual-pt-br/blob/b3952f18bc2eaa72b9bd7c17d2c4653bcad4770d/README.md) e [metadados de tamanho](https://huggingface.co/api/models/ResembleAI/Chatterbox-Multilingual-pt-br?blobs=true), revisão modificada em 10/06/2026.
- **C2:** [Chatterbox — catálogo atual de modelos](https://github.com/resemble-ai/chatterbox/blob/master/README.md), página mutável.
- **C3:** Meta — [MMS português](https://huggingface.co/facebook/mms-tts-por) e [arquivos](https://huggingface.co/facebook/mms-tts-por/tree/main).
- **C4:** Coqui — [XTTS-v2, idiomas e licença](https://huggingface.co/coqui/XTTS-v2).
- **C5:** Neuphonic — [NeuTTS, idiomas documentados](https://github.com/neuphonic/neutts).
- **A1:** Android Developers — [memória e ferramentas](https://developer.android.com/topic/performance/memory), documentação mutável.
- **A2:** Android Developers — [reprodução em segundo plano](https://developer.android.com/media/media3/session/background-playback), documentação mutável.
