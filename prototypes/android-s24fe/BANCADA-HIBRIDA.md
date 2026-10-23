# Bancada híbrida — instrumentação do protótipo Android

Protótipo descartável para a [issue #15](https://github.com/rhlambertucci/voxlibris/issues/15).
Nada aqui é arquitetura de produto. As medições ainda **não foram executadas**: nenhum
aparelho estava conectado por USB no momento em que este documento foi escrito.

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
o motor com a ação `warm` e mede a seguir. A reprodução roda **no mesmo processo** da
preparação de 30 min, para provar que o motor saiu da RAM entre preparar e tocar.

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
  audição contínua sem interrupções.

## Limites

- A reprodução usa `PlaybackParams` (Sonic) a 2,0× sobre áudio preparado em 1,0×. Se o
  produto guardar o áudio já acelerado, o caminho medido aqui é mais caro que o final.
- O laço (`--loop`) repete os arquivos para completar 30 min de relógio. Repetição não
  muda o risco de underrun, mas infla o cache de página.
- Sem fone e sem medição acústica, `physical_audibility_verified` continua `false`.
- A bateria é medida só como percentual e temperatura; com USB conectado o número não
  representa consumo autônomo.
