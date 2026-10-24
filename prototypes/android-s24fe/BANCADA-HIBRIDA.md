# Bancada híbrida — instrumentação do protótipo Android

Protótipo descartável para a [issue #15](https://github.com/rhlambertucci/voxlibris/issues/15).
Nada aqui é arquitetura de produto. A etapa física descrita abaixo foi **executada** no
SM-S721B (Galaxy S24 FE): primeiro áudio e preparos de 1, 5, 10 e 30 minutos têm
registros. O preparo de 30 minutos atingiu o alvo, mas falhou na continuidade em segundo
plano ao apagar a tela. A reprodução preparada completou 30,04 min a 2,0× no player,
com zero underruns observados e sem carregar o motor — ver
[Estado da bancada](#estado-da-bancada) no fim do documento.

## O que foi acrescentado ao protótipo

`NarrationService.kt`

- Ação `prepare-bench`: sintetiza `minutes` de áudio no próprio aparelho e grava WAV PCM
  16-bit mono 24 kHz em `files/prepared/<label>/`, girando de arquivo a cada 5 minutos.
  Registra por trecho: caracteres, ms, segundos de áudio, RTF e PSS. Registra PSS a cada
  2 s. No fim libera o motor e registra PSS antes e depois da liberação.
- Ação `play-prepared`: reproduz os WAV de uma pasta, sem sintetizar, com
  `AudioTrack` + `PlaybackParams` na velocidade pedida. Buffer alvo de 250 ms. Conta
  underruns e fome de buffer, mede o primeiro áudio e registra o PSS. Se o motor ainda
  estiver na RAM, libera e registra o evento `engine_released`.
- Modo `first-audio`: lê a chave `first_audio` do corpus — 12 sentenças literais de 15 a
  19 palavras extraídas dos capítulos I–III — e para ao fim de uma passagem.

`MainActivity.kt`

- Botões para preparar 5 min, 30 min e um capítulo (10 min), reproduzir 30 min a 2,0×,
  e o ensaio de primeiro áudio com sentença curta.
- Encaminha `prepare_minutes`, `prepare_speed`, `prepare_label`, `prepared_folder`,
  `prepared_speed` e `prepared_loop` ao serviço.

`bench.py`

- Orquestra o protocolo por ADB, coleta os JSONL do aparelho e grava cópia em
  `evidence/bench/raw/`. Gera `evidence/bench/bench-results.json` e `.md` em UTF-8.

## Ordem de execução

```powershell
$py = "$env:LOCALAPPDATA\VoxLibris\voice-prototype\.venv\Scripts\python.exe"
cd prototypes\android-s24fe

& $py bench.py install
& $py bench.py first-audio --reps 3
& $py bench.py prepare --minutes 5  --label 5min
& $py bench.py prepare --minutes 10 --label chapter
& $py bench.py prepare --minutes 30 --label 30min
& $py bench.py playback --folder 30min --speed 2.0 --seconds 1800 --loop
& $py bench.py report
```

`first-audio` força a parada do processo antes de cada tentativa fria; a quente, carrega
o motor com a ação `warm` e mede a seguir. O orquestrador atual também reinicia o
processo antes de `prepare` e `playback`, para evitar reaproveitar o comando de uma
atividade antiga. Portanto a reprodução prova que é possível tocar sem carregar o
motor. A liberação do motor no processo que sintetizou é medida separadamente em
`prepare_end`; a reprodução não é uma prova adicional de liberação no mesmo processo.

## Ordem de grandeza esperada

Com RTF mediano de 0,82 medido antes neste aparelho:

| Preparação | Áudio | Parede estimada |
|---|---|---|
| 5 min | 5 min | ~4 min |
| 1 capítulo (10 min) | 10 min | ~8 min |
| 30 min | 30 min | ~25 min |
| Reprodução 2,0× | 30 min de escuta | 30 min |

Total: cerca de 1 h 10 min de bancada, sem contar instalação e tentativas de primeiro áudio.

## O que cada número prova

- **Primeiro áudio frio** inclui carregar o modelo Kokoro FP32 do disco. **Quente**
  inclui só a primeira sentença. A diferença é o custo de inicialização do motor.
  O tempo da atividade sendo aberta fica fora da medida, porque o relógio começa no
  envio do comando pelo painel.
- **RTF** é tempo de parede dividido por segundos de áudio gerados. Abaixo de 1,0 a
  preparação é mais rápida que a leitura em tempo real.
- **PSS antes/depois de liberar** mostra se o motor realmente saiu da RAM. É a evidência
  que faltava para o argumento de que a reprodução do áudio preparado não concorre com
  a síntese.
- **Underruns e fome de buffer** na reprodução preparada respondem à prioridade máxima:
  audição contínua sem interrupções. O indicador de falha é `underrun_events_observed`;
  `starvation_observed_ms` conta o tempo em que a escrita ficou bloqueada por buffer
  cheio, que é contrapressão normal do `AudioTrack` e sobe quando o produtor está
  adiantado em relação ao consumo.

## Limites

- A reprodução usa `PlaybackParams` a 2,0× sobre os WAV preparados. O preparo atual
  usa `speed=1.15` nominal do Kokoro, sem calibração por duração. Portanto 2,0× é
  relativo ao arquivo preparado, não necessariamente à referência sintetizada em 1,0×.
- O rótulo `chapter` pede 10 minutos do corpus `sustained` em laço; não mede um
  capítulo editorial completo. O preparo de 30 minutos também repete esse corpus.
- A reprodução mede PCM. Não mede custo de decodificar Opus nem energia do encoder.
- O laço (`--loop`) repete os arquivos para completar 30 min de relógio. Repetição não
  cobre a variedade de um livro longo e favorece o cache de página; isso pode reduzir
  o custo de I/O em relação a arquivos ainda não lidos.
- Sem fone e sem medição acústica, `physical_audibility_verified` continua `false`.
- A bateria é medida só como percentual e temperatura; com USB conectado o número não
  representa consumo autônomo.

## Estado da bancada

Aparelho: SM-S721B (Galaxy S24 FE), Android 16 / SDK 36 / OneUI 8.5, APK
`0.2-lookahead-discardable`. Evidência bruta em `evidence/bench/raw/`, índices em
`evidence/bench/runs.json`.

### Executado em 23/10/2026

| Medida | Resultado |
|---|---|
| Primeiro áudio, frio (motor descarregado) | 4,784 / 5,162 / 4,764 ms — mediana **4,785 ms** |
| Primeiro áudio, quente | 3,145 / 3,090 / 3,052 ms — mediana **3,090 ms** |
| Preparo de 1 min (fumaça) | 1,3 min de áudio, parede 155 s, RTF **2,06**, PSS pico 661 MiB, 388 MiB após liberar |
| Reprodução preparada a 2,0×, 25 s em laço | **0 underruns**, motor fora da RAM ao fim, PSS pico 397 MiB |

O primeiro áudio caiu de ~16,9 s (bloco de 90 palavras) para 3,1 s quente / 4,8 s frio
ao usar sentenças de 15 a 19 palavras. O resultado mostra o impacto da granularidade
na espera inicial; o tempo de carregar o motor e as condições de execução também
contribuem para a latência observada.

Esses tempos são estimativas instrumentadas de apresentação, não latência acústica
medida por microfone. A meta anterior de 2 s com motor quente não foi atingida.
"Frio" aqui significa processo/motor descarregado; o cache de arquivos do Android
não foi esvaziado entre tentativas.

### Observação: desempenho degradado com o aparelho aquecido

O RTF da fumaça foi 2,06 contra 0,82 medido antes no mesmo aparelho. Durante a execução:

- cpu0 em 400 MHz (máximo 1.959 MHz) e cpu7 em 672 MHz (máximo 2.900 MHz);
- SKIN em 37,7 °C, com o primeiro limiar de estrangulamento em 38,0 °C;
- carregando por USB e sintetizando com 4 threads; a bateria caiu de 28% para 24% em
  15 minutos.

O RTF 2,06 descreve aquela execução degradada. Frequência instantânea baixa e
temperatura alta, isoladamente, não comprovam throttling nem delimitam um pior caso.
Para investigar limitação térmica, registrar também `scaling_max_freq`, máximo de
hardware e temperaturas correntes durante carga sustentada. Os testes curtos de
primeiro áudio e reprodução descrevem somente as condições e durações em que rodaram.

### Retomada de 23/10/2026 — evidência recuperada

- `5min`: 315,45 s de áudio em 274,33 s de parede; RTF total 0,870,
  mediana por trecho 0,746; PSS amostrado 760 → 390 MiB após liberar o motor.
- `chapter` (alvo de 10 minutos, não capítulo editorial): 613,975 s de áudio em
  1.306,41 s de parede; RTF total 2,128, mediana por trecho 0,773; PSS amostrado
  860 → 381 MiB. Sessão recuperada diretamente do aparelho após a interrupção do
  orquestrador; `prepare_end` presente, `engine_released=true`, sem evento de erro.
- O trecho 16 de `chapter` levou 500,92 s para gerar 29,975 s de áudio (RTF 16,711).
  Dentro desse intervalo há uma lacuna de 446,08 s também nos registros de amostragem
  periódica. Isso impede atribuir o atraso inteiro à inferência ou à temperatura.
  A causa da lacuna permanece aberta; preservar o tempo total observado, sem tratá-lo
  como estimativa limpa de desempenho sustentado.
- A liberação registrada significa destruição da instância do motor e redução do PSS;
  no preparo curto restaram aproximadamente 380–390 MiB no processo. Não equivale a
  devolver toda a memória do processo ao sistema.

### Preparo de 30 minutos — alvo atingido, continuidade em segundo plano reprovada

- 1.802,55 s de áudio em 1.450,10 s de parede: **30,04 min em 24,17 min**.
- RTF total **0,804**, mediana por trecho **0,754**, máximo **9,105**.
- PSS amostrado de pico **954 MiB**, antes de liberar **928 MiB**, após liberar
  **108 MiB**. `engine_released=true`; sem evento de erro de síntese.
- Seis WAV PCM mono de 24 kHz / 16 bits, **86.522.664 bytes**. Cabeçalhos, duração
  acumulada e tamanhos conferidos; hashes SHA-256 em `evidence/bench/prepared-files-30min.json`.
- Antes de iniciar: USB alimentando o aparelho, bateria em 93%, temperatura da bateria
  36,3 °C. Ao concluir, 83%. Esses percentuais não medem energia/autonomia, porque
  houve alimentação USB e a tela variou de estado.
- `monitor-30min.jsonl` registrou limite da CPU principal variando, inclusive
  `scaling_max_freq=1.440.000` kHz contra máximo de hardware de 2.900.000 kHz.
  Isso comprova um limite de frequência durante parte da carga, sem provar que toda
  lentidão ou toda mudança de limite tenha causa térmica.
- O leitor informou que apenas apagou a tela. Às 21:27:49, o sistema registrou
  `Stopping service due to app idle`; em seguida ocorreu `service_destroy` no app e
  `FreecessController: FZ` às 21:27:50. A síntese voltou a avançar com o app visível.
  O trecho afetado levou 71,48 s para gerar 7,85 s de áudio. A meta final atingida
  **não aprova geração antecipada com tela apagada** nesta bancada.
- O sinal de falha foi confirmado por `dumpsys activity services org.voxlibris.experiment`:
  nenhum serviço durante uma preparação ainda em andamento. Sequência relevante salva
  em `evidence/bench/service-interruption-30min.txt`. A causa da perda do serviço
  requer reprodução controlada; não foi corrigida nem atribuída ao runtime Kokoro.
- Para uma futura correção da bancada, verificar o tipo e ciclo de vida do serviço
  de preparação separadamente do de reprodução, conforme a
  [documentação oficial de tipos de foreground service](https://developer.android.com/develop/background-work/services/fgs/service-types).
  A documentação distingue processamento de mídia de reprodução; ela não comprova
  sozinha a causa do comportamento observado neste Samsung.

### Reprodução preparada — 30 minutos concluídos

- **1.802,55 s (30,04 min)** de reprodução a 2,0× do arquivo, por duas passagens pelos
  seis WAV. O conteúdo-fonte soma 60,09 min contando a repetição; não são 60 min únicos.
- **Zero underruns observados**, sem evento de erro, sem `stop_requested`; encerramento
  normal por `duration_reached`.
- Motor descarregado no início e no fim: `engine_loaded_at_command=false` e
  `engine_loaded_at_end=false`. Pico de PSS amostrado **74 MiB** (76.112 KiB), num
  processo novo que não carregou o motor TTS.
- Primeiro áudio: estimativa instrumentada de apresentação de **193 ms**.
- Tela apagada por comando ADB após os primeiros segundos: 875 de 884 amostras
  registraram `screen_interactive=false`. Nessas condições o áudio avançou até o fim;
  verificações intermediárias confirmaram o serviço em primeiro plano.
- Bateria permaneceu em 83% com USB alimentando o aparelho; temperatura caiu de
  aproximadamente 38,6 °C para 28,3 °C. A diferença de tela e de carga entre as fases
  impede isolar o efeito do motor sobre temperatura e energia.
- `starvation_observed_ms=1.651.878` representa contrapressão de escrita com buffer
  cheio, não falta de áudio. `physical_audibility_verified=false` continua pendente.
- Índice: `evidence/bench/runs.json`; relatório consolidado: `bench-results.md` / `.json`;
  registros de tela, memória e bateria: `monitor-playback.jsonl`; verificações do
  serviço: `playback-service-checks.jsonl`.

### Comandos para repetir e gerar o relatório

| Etapa | Comando |
|---|---|
| Reprodução de 30 min a 2,0× | `bench.py playback --folder 30min --speed 2.0 --seconds 1800 --loop` |
| Relatório | `bench.py report` |

Antes de recomeçar, registrar com o aparelho ocioso e frio: `dumpsys battery`,
`dumpsys thermalservice` e `scaling_cur_freq` de cpu0 e cpu7 como linha de base. Se
voltar a estrangular durante a preparação, anotar o RTF como limite térmico — não como
desempenho do aparelho. Os WAV de `files/prepared/smoke` podem ser apagados antes de
recomeçar; a pasta `files/kokoro/ready-v1` já está extraída e não precisa ser recopiada.

### Leitura crítica dos resultados

A bancada demonstrou reprodução preparada com uma pegada de memória muito menor que
a fase de geração: pico de 74 MiB num processo novo, contra 954 MiB durante o preparo.
Também mostrou que atingir a meta de áudio em disco não garante continuidade do
preparo com tela apagada. A hipótese híbrida permanece viável para investigação;
resolver e retestar o ciclo de vida da preparação é necessário antes de considerá-la
uma experiência confiável de produto.

O RTF total observado de 0,804 fica acima dos limites médios de 0,667 e 0,500
necessários para gerar enquanto o arquivo toca a 1,5× e 2,0×, respectivamente.
Essa comparação é uma condição matemática sobre a velocidade do arquivo, não uma
aprovação de política: a execução teve suspensão e o speed de síntese não foi
calibrado. Repetir sob condições controladas e analisar também os trechos lentos.

As rotas de otimização da #14 podem reduzir tanto a espera da preparação quanto o
custo da geração progressiva. Esta bancada não estabelece superioridade energética
entre elas e o híbrido; mede um caminho FP32/PCM e mantém a decisão de arquitetura aberta.

## Validações que permanecem necessárias

- **Energia total e autonomia:** comparar o mesmo texto, voz, duração efetiva e saída
  de áudio, com tela apagada e temperaturas iniciais semelhantes. Medir separadamente
  geração, codificação, gravação e reprodução. Na rota antecipada, contabilizar também
  a preparação; medir só a audição responde à autonomia nessa fase, não à energia total.
  Separar ainda uma única escuta de reescutas do mesmo áudio. Fazer coleta local sem
  USB alimentando o aparelho durante o ensaio de descarga; repetir e informar dispersão.
- **Preparo em segundo plano:** antes de usar esta bancada para estimar um livro
  inteiro, reproduzir o desligamento da tela e exigir manutenção do serviço e progresso
  regular até `prepare_end`, sem reabrir a atividade. Preservar falhas como resultados.
- **Velocidade:** usar referência em 1,0× e calibrar duração por corpus antes de
  comparar síntese direta com time-stretch. Para reprodução a s vezes a velocidade do
  arquivo, a condição média necessária é RTF < 1/s; ela não garante ausência de faltas
  porque ignora trechos lentos, retomadas e pausas do processo.
- **Codecs e outras rotas Kokoro:** esta etapa mede apenas sherpa FP32 + WAV PCM.
  Repetir preparação e reprodução com os codecs candidatos e medir tempo, memória,
  energia e qualidade. As otimizações de runtime e precisão investigadas na #14
  permanecem candidatas independentes; os números desta bancada não as comparam.
- **4 GB de RAM:** repetir num aparelho físico dessa faixa, com pressão de memória
  representativa e alternância entre apps. PSS, memória disponível e eventuais mortes
  de processo devem ser observados nas duas fases; um teste bem-sucedido no S24 FE
  não aprova essa compatibilidade.
- **Aceite humano:** as amostras cegas continuam em
  `C:\Users\rhlam\AppData\Local\VoxLibris\voice-prototype\bench-audition\index.html`.
  Cópia independente do checkout, restaurada dos arquivos do commit `4672f6d` e dos
  áudios locais; os dez tamanhos e hashes SHA-256 conferem com o manifesto original.
  A contagem de underruns não comprova conforto, inteligibilidade nem ausência de
  artefatos acústicos. Arquitetura, codec e política de velocidade continuam abertos.
