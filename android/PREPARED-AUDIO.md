# Preparo retomável e reprodução acelerada — #39

Implementação de [#39](https://github.com/rhlambertucci/voxlibris/issues/39), conforme a spec [#24](https://github.com/rhlambertucci/voxlibris/issues/24) e as decisões posteriores de [#12](https://github.com/rhlambertucci/voxlibris/issues/12). O aplicativo não depende de protótipos.

## Uso e execução

No leitor EPUB, **Preparar áudio** oferece 5, 15 ou 30 minutos a partir do ponto, capítulo atual e livro inteiro. Capítulos seguem as âncoras do sumário EPUB 3/NCX, inclusive vários capítulos no mesmo XHTML; partes sem âncora de sumário usam o limite do recurso. Minutos são duração do áudio base, arredondados para a sentença inteira que alcança a meta ou limitados ao texto restante. O livro inclui as partes acessíveis do índice, sem notas identificadas. Preparar não desloca o ponto de leitura. Pedidos entram em fila, com voz, seleção, progresso confirmado, duração e tempo de preparo persistidos.

Cancelar pausa a fila, preservando segmentos confirmados. Retomar continua explicitamente; reabrir nunca dispara geração ou reprodução automática. Sair, apagar a tela ou colocar o leitor em segundo plano cancela o trabalho corrente e libera o motor. O preparo é limitado à tela ativa: não há serviço de síntese ou alegação de execução ilimitada. A #41 acrescenta um serviço somente de reprodução: áudio preparado continua em segundo plano, sem gerar segmentos ausentes; narração imediata pausa. Contratos, interrupções e aceite físico pendente estão em [NARRATION-BACKGROUND.md](NARRATION-BACKGROUND.md). A infraestrutura aceita sessões PDF e recusa seleções que atravessam avisos de extração; interface e narração PDF pertencem à #40.

**Ouvir preparado** usa inicialmente 1,15×, com preferência persistente e opções até 2,0×. Mudar velocidade durante reprodução preparada altera somente `PlaybackParameters(speed, pitch=1)`, mantendo mídia e posição. A síntese permanece em 1,0×; não há multiplicação de velocidades. O Media3 documenta o [time-stretch sem mudança de pitch](https://developer.android.com/reference/androidx/media3/common/PlaybackParameters). Os imediatos 0,9×/1,0× continuam disponíveis.

Se faltar áudio, para com explicação e oferece preparo ou escolha explícita do imediato, sem ressíntese, redução de velocidade ou espera escondida. Voz/configuração/formato incompatíveis com um deslocamento parcial exigem **Recomeçar esta sentença**, preservando o ponto até a decisão. Navegação visual explícita também escolhe uma nova posição. Retomada usa deslocamento de mídia do player, sem dividir tempo global por velocidade.

Ouvir cancela o preparo e libera o TTS; preparar pausa a reprodução. O motor nativo é liberado ao concluir, falhar, cancelar ou iniciar reprodução preparada. Áudio válido pode ser reproduzido sem recursos de voz instalados; a voz escolhida continua compondo sua identidade.

## Persistência e formato

- Kokoro/Sherpa usa configuração verificada da #37, pt-BR, CPU4 e base 1,0×. Gera uma sentença por vez, usando a janela WAV limitada da #38 como entrada.
- `AndroidOpusEncoder`: `MediaCodec`/`MediaMuxer`, mono PCM16 24 kHz → Ogg/Opus nominal **32 kbps**. [Opus em Ogg no muxer requer API 29](https://developer.android.com/reference/android/media/MediaMuxer); versões anteriores recebem requisito explícito e podem continuar no imediato. Sem dependências novas nem garantia de suporte fora do S24 FE Android 16.
- `files/audio/prepared/<job>.pack`: um arquivo por pedido, com streams Ogg/Opus consecutivos e independentes. Room indexa offset/comprimento em bytes, duração, início na linha base do pacote e SHA-256 por stream. Media3 lê somente o intervalo correspondente por fonte local seekable; não cria cópia desempacotada por sentença.
- Identidade SHA-256 inclui arquivo/conteúdo, endereço e texto da ocorrência, voz, hash dos recursos, runtime, normalização/índice, configuração de síntese e versão do empacotamento. Velocidade de reprodução fica fora dela. Outra edição/voz/configuração não reutiliza bytes. Leitura verifica integridade por stream.
- Primeiro acrescenta e sincroniza bytes; depois confirma índice e cursor do pedido **na mesma transação Room**. Encerramento entre operações deixa cauda não confirmada, truncada na recuperação. SQL revertido não avança o cursor. Segmentos confirmados de outro pedido podem ser reutilizados.
- Migração **v11→v12** apenas acrescenta fila, segmentos e preferência, preservando livros, avaliações e pontos; sem migração destrutiva.
- `audio/preparation-temporary/encoding.ogg` limita temporário a uma sentença, substituído na próxima codificação. A janela WAV permanece limitada. Documentos, banco e vozes ficam separados. Reserva de 64 MiB é conferida antes de síntese/empacotamento; falha interrompe sem apagar documentos ou dados. Reserva não é teto de consumo nem comprovação de esgotamento físico.

## Testes reproduzíveis

`PreparedAudioSessionsTest` testa os casos de uso com fronteiras externas controladas e pacotes reais: fila, minutos, cancelamento/retomada, falha de confirmação, cauda incompleta, identidade/invalidação/corrupção, falta de áudio e posição parcial em velocidades diferentes. Não comprova Opus, Room ou áudio real.

`PreparedAudioPersistenceTest` usa Room em disco, migração real v11→v12, falha SQL via trigger, arquivos e **MediaCodec/MediaMuxer/Media3 reais**. A origem é PCM senoidal controlado; não comprova Kokoro ou qualidade auditiva. `PreparedAudioProcessTest` deixa preparo suspenso após o primeiro commit e cauda incompleta; o script encerra o processo entre escrita/leitura e verifica recuperação e retomada explícita, em banco/diretório próprios.

```powershell
$env:ANDROID_HOME = '<Android SDK>'
.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --tests 'br.com.voxlibris.reader.*' --console=plain
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s <serial> shell am instrument -w -e class br.com.voxlibris.PreparedAudioPersistenceTest br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner
.\verify-prepared-audio-process.ps1 -Serial <serial> -Adb <adb>
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug --console=plain
```

`PreparedAudioUiTest` é opt-in: exige Kokoro já instalado e usa Compose, Readium, Room, Sherpa, Opus e Media3 reais. Prepara parcialmente e integralmente um EPUB autoral compacto, pausa/retoma, muda velocidades e confere o ponto após recriação. Registra tempo, PSS, heap nativo, estado/carga da bateria e início observado em `Android/data/br.com.voxlibris/files/qa/preparation/live-compact-corpus.json`. O intervalo até o checkpoint `isPlaying` inclui polling/overhead; não é medição acústica. Bateria indisponível, carregador e intervalos curtos não autorizam inferir consumo por livro. O corpus compacto não substitui romance representativo.

```powershell
# S24 FE desbloqueado, recursos locais, nenhuma outra preparação ativa.
adb -s <serial> shell am instrument -w -e preparationLive true -e class br.com.voxlibris.PreparedAudioUiTest br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner
adb -s <serial> pull /sdcard/Android/data/br.com.voxlibris/files/qa/preparation <pasta-local>
```

## Validação e aceite físico

Somente um emulador Android 16 API 36 x86_64 estava conectado; o S24 FE não estava disponível. Resultados e limitações: [registro da validação](qa/preparation-validation-20261027.md). Não inferir aceite físico, fidelidade auditiva ou meta de 1 s no S24 FE a partir do emulador.

Pendente no S24 FE: livro representativo, minutos/capítulo/livro inteiro, cancelamento durante síntese, retomada após encerramento real, áudio/destaque com repetições/notas/capítulos, Alex/Santa/Dora, 1,15×/1,5×/2,0×, ponto após reabertura e reprodução sem TTS carregado. Medir início até 1 s nas condições locais e registrar memória, bateria e tempo total; não há prazo integral nem teto de consumo aprovado. Falta física de espaço e aceite auditivo permanecem manuais. A rodada de 30 minutos, tela apagada e Bluetooth depende também da #41.
