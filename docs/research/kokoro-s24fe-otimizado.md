# Pesquisa Técnica: Otimização da Execução de Kokoro no Samsung Galaxy S24 FE

**Documento:** docs/research/kokoro-s24fe-otimizado.md  
**Data:** 23 de outubro de 2026  
**Investigação vinculada:** [GitHub Issue #14](https://github.com/rhlambertucci/voxlibris/issues/14)  
**Meta da investigação:** Avaliar combinações de pacote, precisão e runtime de execução de Kokoro para alcançar primeiro áudio em até 5 s (motor descarregado) / 2 s (motor carregado) e narração sustentada em reprodução 2× no Galaxy S24 FE, preservando a voz Alex (pm_alex, ID 43) como principal e a disponibilidade de Santa (pm_santa, ID 44) e Dora (pf_dora, ID 42).

---

## 1. Contexto e Diagnóstico da Medição Anterior

Os resultados físicos documentados em [prototypes/android-s24fe/RESULTS.md](https://github.com/rhlambertucci/voxlibris/blob/e6e565f08da9a32b60b67afa1b33dba00fc35ed2/prototypes/android-s24fe/RESULTS.md) (encerrados com aprovação formal do leitor na [Issue #9](https://github.com/rhlambertucci/voxlibris/issues/9#issuecomment-6373684311)) estabeleceram o marco de referência no Galaxy S24 FE:

- **Configuração testada:** Kokoro FP32 (kokoro-multi-lang-v1_0, SHA-256 40f62b166ac8164b0627ef48a0b358eda0985e272fb03ef5252e7206305da11), runtime sherpa-onnx 1.13.8 AAR (SHA-256 633c24321e06b1fe79feafa03ea16cbc0f8a286641e2da3559bac91bdb13bd96), 4 threads de CPU ARM, voz Alex (pm_alex, ID 43).
- **Sucesso em reprodução 1×:** Síntese em 1,15 e reprodução 1× sustentou 30 minutos contínuos com zero eventos de falta de áudio (*buffer underrun*) e conforto auditivo confirmado pelo leitor. O controle de fila da versão 0.2 (2 enfileirados + 1 gerando + 1 tocando) evitou o esgotamento observado na 0.1.
- **Falha em reprodução 2×:** A sessão 1792784207713-fast-43 (síntese 1,00 e reprodução 2×) não completou o ensaio de 10 minutos: sofreu 3 faltas de áudio, totalizando 28,68 s de espera antes de ser interrompida com 48,03 s de áudio apresentado. O RTF mediano dos trechos foi de **0,824** (máximo 0,841).
- **Latência do primeiro áudio:** Medida em **16,85 s** (motor já carregado) e estimada em até 20,22 s.
- **Retomada de cauda parcial:** Ao restaurar um ponto salvo no meio de um trecho (restavam 10,583 s de áudio), a reprodução reiniciou corretamente, mas houve uma falta subsequente de **1,425 s** até o trecho seguinte ficar pronto.

### Diagnóstico Técnico das Causas Raiz

1. **A barreira física do 2× na CPU:**  
   A reprodução em velocidade 2× consome áudio a uma taxa de 2,0 segundos de áudio por segundo de tempo real. Para não haver esgotamento do buffer, a taxa de tempo real de síntese (RTF — *Real-Time Factor*, definido como 	empo_de_inferência / duração_do_áudio) precisa ser estritamente inferior a **0,500** em regime permanente (com margem recomendada de RTF $\le$ 0,35 para absorver trechos complexos e variações térmicas). Como o RTF mediano medido na CPU do S24 FE foi de **0,824**, a CPU levou ~0,82 s para gerar cada 1,0 s de áudio, enquanto o reprodutor consumiu esse mesmo 1,0 s em 0,50 s. O déficit de 0,324 s por segundo de áudio reproduzido drena qualquer fila finita, tornando o esgotamento inevitável na configuração CPU FP32 pura.
2. **O gargalo do primeiro áudio (Granularidade do Pipeline):**  
   O APK do protótipo alimentava o motor com parágrafos inteiros (~484 a 508 caracteres, que geravam ~26 a 29 s de áudio PCM). Com RTF de ~0,82, gerar 26 s de PCM exige cerca de 21 s de computação contínua. Embora a carga do motor em memória tenha levado apenas ~1,0 s na primeira execução, o início da reprodução ficou bloqueado aguardando o término da síntese de todo o parágrafo.
3. **Comportamento de cauda e acúmulo de memória:**  
   Ao retomar a leitura em um ponto intermediário, o trecho remanescente era curto (~10,5 s), mas o motor demorou ~8,6 s para sintetizá-lo e só então disparou a síntese do trecho seguinte, sem tempo hábil para preencher a fila.

---

## 2. Metodologia e Critérios de Análise

Neste relatório, as fontes de informação são categorizadas rigorosamente:
- **Código e Documentação Primária Oficial:** Especificações do produtor, código-fonte de runtimes (sherpa-onnx, LiteRT-LM, onnxruntime), schemas de configuração e commits/releases oficiais.
- **Medições de Terceiros:** Resultados de benchmarks publicados por desenvolvedores em modelos idênticos, porém executados em outros dispositivos (ex.: Galaxy S26, Pixel 10 Pro, iPhone 15). Tais valores ilustram ordens de grandeza e comportamentos relativos de arquitetura, mas **não constituem medição no S24 FE**.
- **Inferências Técnicas:** Deduções matemáticas e lógicas decorrentes das leis de consumo/produção de áudio e das restrições de pipeline, claramente identificadas como tal.

Critérios avaliados:
1. Suporte a português brasileiro (pt-br) e frontend textual (G2P e normalização).
2. Fidelidade e identidade das vozes (pm_alex, pm_santa, pf_dora).
3. Compatibilidade de empacotamento com Android (AAR, Maven, estabilidade de toolchain NDK/CMake/Bazel).
4. Suporte a controle de velocidade (síntese vs reprodução).
5. Granularidade de streaming e isolamento de memória (bloqueio de vazamentos e crescimento ilimitado de buffers).
6. Licenciamento por componente (pesos, frontend fonético, bibliotecas nativas).

---

## 3. Avaliação Comparativa das Rotas Técnicas

### Rota 1: Sherpa-ONNX FP32 com Pipeline Incremental por Sentença (CPU)

- **Artefatos e Versões:**  
  - Modelo: kokoro-multi-lang-v1_0.tar.bz2 (349.906.910 bytes, SHA-256 c5f7e2d2caf082bc1d20fb70334a61d99d20b484500aad32e7cf84c128ea3298), contendo model.onnx (SHA-256 40f62b166ac8164b0627ef48a0b358eda0985e272fb03ef5252e7206305da11).
  - Runtime: sherpa-onnx 1.13.8 AAR (utilizado no protótipo) ou v2.0.0 (lançado em 23/10/2026).
- **Contrato de Execução e Streaming no Código-Fonte:**  
  A inspeção de sherpa-onnx/csrc/offline-tts-kokoro-impl.h revela aspectos cruciais do motor:
  1. O método Generate(text, config, callback) realiza internamente a divisão do texto em sentenças (por pontuação, min_words e max_words).
  2. A inferência do modelo ONNX é executada em lotes de sentenças unitárias (atch_size = 1).
  3. **Acúmulo de Memória Interno:** A cada sentença processada, o motor executa ns.samples.insert(ans.samples.end(), audio.samples.begin(), audio.samples.end());, acumulando *todas as amostras de PCM* na estrutura GeneratedAudio ans, mesmo quando um callback é fornecido. O callback só é notificado após a conclusão da sentença inteira.
  4. Portanto, fornecer um texto longo (capítulo ou múltiplos parágrafos) a uma única chamada generate() gera alocação contínua de memória e posterior cópia de grandes vetores FloatArray pela fronteira JNI.
- **Viabilidade de Redução do Primeiro Áudio:**  
  *Inferência técnica sustentada por cálculo:* Se a aplicação segmentar o texto previamente e submeter para o generate() apenas a **primeira sentença** (ex.: 15 palavras, ~70 caracteres, gerando ~3,5 s de áudio PCM):
  - Tempo de síntese da 1ª sentença no S24 FE a RTF 0,82: {,}5 \times 0{,}82 \approx 2{,}87\text{ s}$.
  - Com motor previamente carregado (custo zero de carga): o primeiro áudio estaria pronto em **~2,87 s** (próximo à meta de 2 s).
  - Com motor descarregado (carga medida em ~1,0 s): início total em **~3,87 s** (abaixo da meta de 5 s).
- **Inviabilidade em 2×:**  
  Mesmo com o início incremental de primeira sentença, a velocidade permanente de geração da CPU permanece limitada pelo RTF de ~0,82. Ao reproduzir em 2×, a taxa de consumo ({,}0\text{ s}/\text{s}$) excede a taxa de produção ({,}22\text{ s}/\text{s}$), esgotando o buffer após algumas dezenas de segundos de reprodução contínua.
- **Frontend pt-BR e Licenciamento (Atenção à mudança em v2.0.0):**  
  - No sherpa-onnx 1.13.8, o espeak-ng estava embutido nativamente na biblioteca (kokoro-data-dir=espeak-ng-data), sob licença GPL-3.0.
  - No sherpa-onnx v2.0.0 ([PR #4055](https://github.com/k2-fsa/sherpa-onnx/pull/4055) / [Issue #3731](https://github.com/k2-fsa/sherpa-onnx/issues/3731)), o mantenedor removeu completamente espeak-ng e piper-phonemize para tornar o repositório Apache-2.0 puro. Para pt-BR funcionar na v2.0.0, a aplicação precisaria fornecer um arquivo léxico exaustivo ou integrar uma biblioteca externa de fonemização via phoneme_codepoints / 	okens.

---

### Rota 2: Sherpa-ONNX INT8 na CPU

- **Artefatos e Versões:**  
  - Modelo: kokoro-int8-multi-lang-v1_0.tar.bz2 (132.303.094 bytes, tag 	ts-models), contendo model.int8.onnx.
  - Runtime: sherpa-onnx 1.13.8 / v2.0.0.
- **Evidências Documentais Primárias de Inviabilidade:**  
  Embora o tamanho do modelo seja reduzido de 350 MB para 132 MB, relatórios formais documentam que a quantização INT8 de Kokoro via ONNX Runtime em processadores ARM móveis é disfuncional:
  1. **Degradação de Velocidade em CPU ARM ([Issue #2374](https://github.com/k2-fsa/sherpa-onnx/issues/2374)):** Em testes em arquitetura ARM (iPhone 15), o modelo INT8 apresentou latência de síntese de **39,13 s** contra **19,41 s** do modelo FP32 (o dobro do tempo), com ganho irrisório de pegada de memória em execução (786 MB vs 837 MB).
  2. **Inversão de RTF no Android ([Issue #3754](https://github.com/k2-fsa/sherpa-onnx/issues/3754)):** Em testes controlados no Pixel 10 Pro (ARM64, Android 16), o INT8 a 4 threads obteve RTF de **~0,62**, sendo mais lento que o FP32 (RTF **0,48–0,51**). A sobrecarga de dequantização e a falta de aceleração eficiente de kernels GEMM INT8 em CPU mobile anulam a redução de precisão.
  3. **Defeito Crítico de Corrupção de Áudio ([Issue #3754](https://github.com/k2-fsa/sherpa-onnx/issues/3754)):** O motor INT8 apresenta falha intermitente em que sentenças inteiras retornam como lixo com saturação de trilho (*rail-pinned*), onde todas as amostras ficam cravadas em +1,0 (+32767 no PCM 16-bit). O sintoma é um estalo súbito seguido de silêncio DC total que suprime o texto falado. A ocorrência depende do histórico de chamadas do motor. O modelo FP32 sob as mesmas condições não sofreu nenhuma falha em dezenas de ensaios.
  4. **Ruído Harmônico Parasita:** O áudio INT8 gera dois tons estacionários a exatamente 4,8 kHz e 9,6 kHz (frequência de quadro da iSTFT e seu harmônico), perceptíveis em pausas intervocais como um chiado contínuo agudo.
- **Conclusão Técnica:** A Rota 2 está **reprovada documentalmente**. O Kokoro INT8 em CPU não atinge RTF < 0,50 e introduz falhas inaceitáveis de fidelidade acústica.

---

### Rota 3: Kokoro LiteRT / LiteRT-LM Omni via GPU Delegate (kokoro_int8_gpu_fp16.litertlm)

- **Artefatos e Versões:**  
  - Repositório Hugging Face: [litert-community/Kokoro-82M](https://huggingface.co/litert-community/Kokoro-82M) (Apache-2.0, commit/revisão 81e43a025bccabcbbd487f08bc3ebd65b5fc7295).
  - Arquivo recomendado: kokoro_int8_gpu_fp16.litertlm (295 MB).
  - Runtime: [Google AI Edge LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) (módulo //omni).
- **Arquitetura Híbrida do Pacote:**  
  O .litertlm empacota internamente:
  - **Modelo Acústico:** Codificador de texto Kokoro, preditores de prosódia/duração e decodificador quantizados dinamicamente em INT8, com 6 LSTMs bidirecionais fundidos em um operador nativo customizado. Executa na **CPU**.
  - **Vocoder ISTFTNet:** Gerador convolucional quantizado em INT8 com ativações em ponto flutuante, projetado especificamente para execução na **GPU** via GPU Delegate do LiteRT (OpenCL / Vulkan / Metal).
  - **Re-exportação FP16-Safe:** A versão *_fp16.litertlm reescalona as fases dos geradores senoidais e substitui reduções sum por mean, garantindo que os tensores intermediários não estourem a faixa de representação FP16 da GPU. (As versões antigas sem sufixo _fp16 produziam ruído estático em GPUs FP16).
  - **iSTFT:** A transformação espectral final inversa roda em C++.
- **Frontend Textual e Suporte a pt-BR:**  
  - Frontend próprio em C++ integrado diretamente no runtime (sem dependência de espeak-ng).
  - G2P e normalização para português brasileiro (pt-BR) embutidos.
  - Avaliação de qualidade documentada pelo produtor (benchmark de 100 sentenças difíceis por idioma): taxa de erro de palavras (WER) em português de apenas **0,80%** (a mais baixa entre os idiomas latinos). Em teste direto contra o fonemizador oficial do Kokoro (misaki + espeak-ng), gerou **fonemas idênticos** em 100% do conjunto de validação pt-BR.
- **Identidade e Disponibilidade das Vozes:**  
  O bundle contém todas as 54 matrizes de estilo do Kokoro v1.0, incluindo os perfis de interesse:
  - pm_alex (ID 43 / estilo Alex).
  - pm_santa (ID 44 / estilo Santa).
  - pf_dora (ID 42 / estilo Dora).
- **Métricas Documentadas por Terceiros (Ordens de Grandeza):**  
  Em execução com o executável de referência omni_runner (4 threads CPU + GPU FP16):
  - **Galaxy S26 (Snapdragon 8 Elite, Adreno):**
    - Síntese de parágrafo de 18,3 s: **2,2 s** na GPU FP16 (RTF **0,12**), contra 4,8 s na CPU (RTF 0,26).
    - Memória de pico (VmHWM): **340–360 MB** na GPU, contra 915–930 MB na CPU.
  - **Pixel 10 Pro (Tensor G5, GPU PowerVR):**
    - RTF na GPU FP16: **0,50** (memória 400–505 MB).
  - **Tempo de inicialização do motor:** 1,2 a 3,0 s na GPU (compilação e carregamento de shaders OpenCL em cache); ~0,5 s na CPU.
- **Potencial para o S24 FE (Exynos 2400e / Xclipse 940):**  
  *Inferência técnica:* O Galaxy S24 FE internacional é equipado com o SoC Samsung Exynos 2400e, cuja GPU Xclipse 940 é baseada na arquitetura AMD RDNA3 com suporte maduro a OpenCL 3.0 e Vulkan 1.3. Se o desempenho do S24 FE na GPU ficar na faixa intermediária entre o Pixel 10 Pro e o S26 (ex.: RTF entre **0,20 e 0,35**):
  1. A reprodução em 2× (que exige RTF < 0,50) seria **plenamente sustentada com margem folgada de segurança**.
  2. O primeiro áudio de uma sentença inicial (~3,5 s de áudio) seria sintetizado em menos de **1,0 s**, cumprindo as metas de 5 s descarregado / 2 s carregado.
  3. A pegada de memória cairia de ~950 MiB (do sherpa FP32) para a faixa de **350–500 MiB**, aproximando-se do requisito de viabilidade em dispositivos de recursos restritos.
- **Limitações e Riscos Técnicos Críticos:**  
  1. **Disponibilidade de Empacotamento Android (AAR):** O módulo omni do repositório google-ai-edge/LiteRT-LM está sob desenvolvimento ativo e **ainda não está empacotado no AAR oficial publicado no Google Maven** (com.google.ai.edge.litertlm:litertlm-android contém apenas a API para LLMs generativos de texto). Para utilizá-lo no Android, é necessário compilar a biblioteca nativa ou o binário omni_runner a partir do código-fonte utilizando Bazel e Android NDK (testado com NDK r28c).
  2. **Compatibilidade dos Shaders OpenCL da GPU Samsung/AMD:** O LiteRT GPU delegate foi extensivamente validado em Adreno e Apple Silicon. A compatibilidade e precisão dos kernels FP16 na GPU AMD Xclipse do Exynos 2400e precisam de prova física de bancada. Caso ocorram artefatos, o runner possui a flag --force_fp32_on_gpu (que dobra a latência para ~0,24 RTF no S26, ainda abaixo de 0,50).
  3. **Controle de Velocidade Ausente no Grafo:** A interface C++ do OmniEngine não expõe um parâmetro de velocidade de fala (speed ou length_scale) no grafo de inferência (ao contrário do sherpa-onnx). O controle de velocidade (síntese rápida ou reprodução 2×) teria de ser realizado obrigatoriamente via processamento de sinal (*time-stretching*) no tocador de áudio (Sonic / ExoPlayer) a partir do fluxo PCM de 24 kHz.
- **Licença:** 100% permissiva (**Apache-2.0**) em todos os níveis: pesos originais Kokoro (Apache-2.0), runtime LiteRT-LM (Apache-2.0) e frontend C++ (Apache-2.0, sem eSpeak-NG).

---

### Rota 4: ONNX Runtime Mobile Direto (CPU ou NNAPI)

- **Viabilidade e Lacunas Técnicas:**  
  A tentativa de consumir diretamente os modelos ONNX brutos de Kokoro através do SDK com.microsoft.onnxruntime:onnxruntime-android enfrenta barreiras práticas severas:
  1. **Ausência de Frontend Fonético no Android:** O ONNX Runtime é estritamente um motor de inferência de tensores; ele não possui nenhum componente de processamento de texto ou G2P. Toda a cadeia fonética de pt-BR teria de ser reescrita ou integrada em C++ no aplicativo.
  2. **Complexidade de Pipeline de Vocoder:** A geração de áudio no Kokoro exige a conversão de mel-espectrogramas intermediários via vocoder e iSTFT. No ONNX direto, toda essa coordenação precisaria ser implementada manualmente na camada de aplicação.
  3. **Aceleração por Hardware Nula no Exynos:** O backend NNAPI do Android foi declarado obsoleto (*deprecated*) a partir do Android 15 e falha em grafos com dimensões dinâmicas complexas como os do Kokoro, caindo para CPU. O backend QNN é exclusivo para chipsets Qualcomm Hexagon DSP e não se aplica ao Exynos 2400e. Na CPU, o ONNX Runtime usa o XNNPACK — exatamente o mesmo motor já encapsulado pelo sherpa-onnx.
- **Conclusão:** Não oferece qualquer benefício de desempenho sobre a Rota 1 e impõe um custo desproporcional de manutenção.

---

## 4. Matriz Comparativa Sintética

| Dimensão | Rota 1: Sherpa FP32 (Otimizado) | Rota 2: Sherpa INT8 | Rota 3: LiteRT GPU FP16 (.litertlm) | Rota 4: ONNX Runtime Direto |
| :--- | :--- | :--- | :--- | :--- |
| **Precisão & Dispositivo** | FP32 na CPU (ARM NEON) | INT8 na CPU | INT8 (CPU) + FP16 Vocoder (GPU) | FP32 na CPU |
| **Modelo / Tamanho** | kokoro-multi-lang-v1_0 (350 MB) | kokoro-int8-multi-lang-v1_0 (132 MB) | kokoro_int8_gpu_fp16.litertlm (295 MB) | Kokoro-82M ONNX (~350 MB) |
| **Frontend pt-BR** | eSpeak-NG (v1.13.8) ou externo (v2.0) | eSpeak-NG (v1.13.8) | Nativo C++ integrado (WER 0,80%) | Inexistente (exige implementação) |
| **Identidade Vozes** | Alex (43), Santa (44), Dora (42) | Alex (43), Santa (44), Dora (42) | Alex, Santa, Dora (todas 54 vozes) | Depende de empacotamento manual |
| **RTF Observado / Esperado** | ~0,82 (Medido no S24 FE) | ~0,62 (Pior que FP32 em ARM) | ~0,12 (S26) / ~0,50 (Pixel 10 Pro) | ~0,82 (equivalente ao Sherpa CPU) |
| **Viabilidade em 2×** | **Inviável** (RTF 0,82 > 0,50) | **Inviável** (RTF ~0,62 > 0,50) | **Alta Probabilidade** (estimado < 0,35) | **Inviável** |
| **1º Áudio (Sentença Curta)** | ~2,5 s (carregado) / ~3,9 s (frio) | Mais lento que FP32 | < 1,0 s (GPU) + 1–2 s carga | ~2,5 s (carregado) |
| **Pico de Memória (RAM)** | ~850–960 MiB | ~780–840 MiB | **~340–500 MiB** | ~850–950 MiB |
| **Streaming / Fila** | Callback por sentença; acúmulo em ns | Callback por sentença | Chunks de áudio via OmniSession | Manual |
| **Empacotamento Android** | AAR pré-compilado pronto | AAR pré-compilado pronto | Exige build C++ Bazel / NDK r28c | AAR Maven pronto |
| **Licenciamento** | GPL-3.0 (v1.13.8) / Apache-2.0 (v2.0) | GPL-3.0 (v1.13.8) | **100% Apache-2.0** | Apache-2.0 |
| **Estabilidade Acústica** | Auditada e aceita em 1× | **Reprovada** (estalo/silêncio/chiado) | Requer validação no Exynos | Não testada |

---

## 5. Proposta para o Próximo Experimento Físico e Auditivo

Com base na fundamentação técnica, propõe-se um novo **experimento físico e auditivo de bancada**, estritamente delimitado, sem alterações no aplicativo de produção nem no mapa de decisões.

### Seleção das Candidatas para o Experimento

1. **Candidata Primária (Para viabilizar 2× e eficiência de RAM):**  
   **LiteRT-LM com kokoro_int8_gpu_fp16.litertlm (GPU OpenCL).**  
   É a única rota concretamente documentada capaz de quebrar a barreira de RTF < 0,50 e reduzir substancialmente o uso de RAM no ecossistema Android.
2. **Candidata Secundária (Para início rápido imediato e controle de contingência):**  
   **Sherpa-ONNX FP32 v1.13.8 com pipeline de streaming por sentença na CPU.**  
   Mantém a qualidade de áudio já aceita pelo leitor e testa a hipótese de que a latência inicial de 16,85 s era causada exclusivamente pelo tamanho do parágrafo, servindo de piso de segurança funcional em 1×.

---

### Protocolo de Teste da Candidata 1: LiteRT-LM GPU no Galaxy S24 FE

#### Metodologia de Execução de Baixo Atrito
Para evitar o esforço prematuro de integrar JNI complexa e arquitetura de app antes de comprovar o hardware:
- Compilar o binário nativo omni_runner para ndroid_arm64 via Bazel (azel build -c opt --config=android_arm64 //omni:omni_runner).
- Enviar via db push o executável, as bibliotecas dinâmicas do acelerador GPU (prebuilt/android_arm64/*.so) e o modelo kokoro_int8_gpu_fp16.litertlm para /data/local/tmp/omni/ no Galaxy S24 FE.
- Executar os ensaios diretamente no shell do aparelho via script de automação de medição.

#### Hipóteses Falsificáveis
- **H1 (Estabilidade de Shaders na GPU AMD Xclipse):** O executável roda com --backend=gpu sem travamento, erro de compilação de shader OpenCL ou geração de ruído estático em FP16. (Se falhar em FP16, testar --force_fp32_on_gpu).
- **H2 (Sustentação de 2×):** O RTF mediano medido na síntese de 10 sentenças consecutivas em português do corpus padronizado é estritamente **inferior a 0,35** (margem de 30% abaixo do teto de 0,50).
- **H3 (Consumo de RAM):** O pico de memória residente (VmHWM) durante a síntese na GPU permanece **abaixo de 500 MB**.
- **H4 (Primeiro Áudio):** O tempo de síntese da primeira sentença do corpus (~3 a 4 s de áudio) em execução quente é **inferior a 1,2 s**.
- **H5 (Fidelidade e Conforto de Voz):** O áudio gerado com a voz Alex (pm_alex) através do frontend C++ próprio do LiteRT é indistinguível ou superior em clareza ao áudio de referência do ensaio FP32 em audição humana cega realizada pelo leitor.

---

### Protocolo de Teste da Candidata 2: Sherpa-ONNX FP32 por Sentença

#### Metodologia de Execução
No código do protótipo Android existente (ndroid-s24fe), ajustar unicamente a estratégia de submissão do texto ao generate():
- Quebrar o texto em sentenças curtas (delimitadas por ., !, ?, :) com tamanho médio de 15 a 20 palavras.
- Disparar a reprodução no player imediatamente após a conclusão da **primeira sentença**.
- Manter uma janela deslizante de 2 sentenças à frente na fila de geração, destruindo instâncias de áudio já tocadas para impedir vazamento de FloatArray.

#### Hipóteses Falsificáveis
- **H6 (Primeiro Áudio em CPU):** O tempo decorrido entre o comando de play e o início da emissão sonora no player fica **abaixo de 3,0 s** com o motor carregado e **abaixo de 4,5 s** com o motor frio.
- **H7 (Estabilidade de Memória):** Durante 10 minutos de leitura contínua em 1×, a memória PSS do processo se estabiliza sem acúmulo contínuo (variação máxima < 10% entre o minuto 2 e o minuto 10).
- **H8 (Continuidade na Retomada de Cauda):** Ao simular interrupção no meio de uma frase, a regeneração da cauda parcial inicia em menos de 1,5 s sem provocar falta de áudio na transição para a frase seguinte.

---

## 6. Rastreabilidade das Fontes Primárias

1. **Protótipo S24 FE e Medições Anteriores:**  
   - Relatório canônico: [prototypes/android-s24fe/RESULTS.md](https://github.com/rhlambertucci/voxlibris/blob/e6e565f08da9a32b60b67afa1b33dba00fc35ed2/prototypes/android-s24fe/RESULTS.md).
   - Definições e hashes do pacote: [prototypes/android-s24fe/inputs.json](https://github.com/rhlambertucci/voxlibris/blob/e6e565f08da9a32b60b67afa1b33dba00fc35ed2/prototypes/android-s24fe/inputs.json).
   - Resolução da medição anterior: [GitHub Issue #9 (comentário de aprovação)](https://github.com/rhlambertucci/voxlibris/issues/9#issuecomment-6373684311).
2. **Repositório Sherpa-ONNX:**  
   - Tag oficial de modelos TTS: 	ts-models ([API GitHub Releases](https://api.github.com/repos/k2-fsa/sherpa-onnx/releases/tags/tts-models)).
   - Implementação de Kokoro TTS: [sherpa-onnx/csrc/offline-tts-kokoro-impl.h](https://github.com/k2-fsa/sherpa-onnx/blob/master/sherpa-onnx/csrc/offline-tts-kokoro-impl.h).
   - Remoção de espeak-ng e quebra de compatibilidade v2.0.0: [PR #4055](https://github.com/k2-fsa/sherpa-onnx/pull/4055) e [Issue #3731](https://github.com/k2-fsa/sherpa-onnx/issues/3731).
   - Relato de lentidão de Kokoro INT8 em ARM: [Issue #2374](https://github.com/k2-fsa/sherpa-onnx/issues/2374).
   - Relato de corrupção de áudio e piora de RTF de Kokoro INT8 em Android/ARM: [Issue #3754](https://github.com/k2-fsa/sherpa-onnx/issues/3754).
3. **LiteRT e LiteRT-LM (Google AI Edge / Hugging Face):**  
   - Modelo e documentação de conversão: [litert-community/Kokoro-82M](https://huggingface.co/litert-community/Kokoro-82M) (Revisão 81e43a025bccabcbbd487f08bc3ebd65b5fc7295, modificada em 22/10/2026).
   - Runtime de inferência: [Google AI Edge LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) (módulo //omni).
   - Modelo base de pesos: [hexgrad/Kokoro-82M](https://huggingface.co/hexgrad/Kokoro-82M) (Apache-2.0).
