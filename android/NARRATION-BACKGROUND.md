# Reprodução em segundo plano — #41

Continuação da narração de EPUB/PDF e do áudio preparado, subordinada à spec #24. Reprodução e preparação continuam separadas. O aceite físico no Galaxy S24 FE permanece pendente; controles em emulador não comprovam Bluetooth, chamada real ou qualidade auditiva.

## Contrato de uso

- **Áudio preparado:** continua ao apagar a tela ou colocar o leitor em segundo plano enquanto houver segmentos preparados válidos. Não sintetiza ao alcançar uma lacuna: pausa com explicação e exige uma escolha explícita.
- **Narração imediata:** pausa ao sair da tela, preservando o ponto e orientando a preparar áudio. Não há síntese ilimitada em segundo plano.
- **Preparo:** sair da tela cancela o trabalho corrente e libera o motor; os segmentos confirmados permanecem disponíveis para retomada explícita. Mudança de configuração não equivale a abandonar a tela.
- **Controles:** a sessão Media3 oferece play/pausa na notificação e nos controles de mídia compatíveis, incluindo Bluetooth convencional, sem integração Android Auto. A notificação identifica livro/voz e abre o livro correspondente. Fechar o livro encerra a sessão; remover a tarefa pausa e solicita a parada do serviço.
- **Interrupções:** perda de foco, supressão de áudio e desconexão de saída pausam. Ganho de foco, reconexão e reabertura não autorizam áudio. Retomar exige Ouvir ou um comando explícito de play nos controles de mídia.
- **Morte do processo:** não há restauração automática de reprodução. Reabrir recupera o ponto confirmado no Room; um término abrupto pode perder o intervalo desde o último checkpoint, aproximadamente 200 ms em execução normal. Não se promete persistência de um callback que o Android não entregou.

## Responsabilidades e limites Android

`PlaybackService` é um `MediaSessionService` com `android:exported="false"`, tipo `mediaPlayback` e dono único do `ExoPlayer`, sessão, notificação e foco. Aplicativos de terceiros não podem vincular-se diretamente ao serviço nem enviar comandos de mídia/URIs por essa entrada. `Media3SentencePlayer` usa um `MediaController` na main thread; a tela conserva o cursor de sentenças e a síntese. O serviço mantém a reprodução, não uma fila autônoma de síntese/preparo. O funcionamento dos controles de sistema/Bluetooth com essa configuração permanece sujeito ao aceite físico descrito abaixo.

Media3 usa atributos de fala (`USAGE_MEDIA`/`AUDIO_CONTENT_TYPE_SPEECH`), tratamento de saída ruidosa e `WAKE_MODE_LOCAL`: bloqueio parcial somente enquanto a reprodução o requer, sem manter a tela acesa. O manifesto declara `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` e `POST_NOTIFICATIONS`. O canal de mídia é `voxlibris_playback`; a declaração de permissão não comprova exibição em todos os aparelhos/configurações.

Os clipes preparados usam `PackedAudioDataSource`: cada URI identifica caminho, offset e comprimento de um stream Ogg/Opus no pack original. Não há extração nem cópia por frase; o player recebe mídia buscável e reporta deslocamento de mídia independentemente da velocidade.

Interrupções são comunicadas por `EXTRA_INTERRUPTED`, além dos eventos do player. O cliente aguarda o reconhecimento de `ACTION_STOP` antes de liberar o controller, com fallback limitado de 3 s. O serviço libera player/sessão e remove a notificação ao ser destruído. Não há reivindicação de execução ilimitada nem recriação automática após morte do processo.

`ACTION_STOP` para o player e remove os itens de mídia antes de solicitar a parada do serviço. Se uma atualização pendente da notificação gerar outro start sem reprodução, `onStartCommand` encerra somente o `startId` correspondente por `stopSelfResult`. Não há `stopSelf()` agendado: um novo play limpa o pedido de parada e não é atingido por temporizador antigo. A remoção da tarefa sinaliza interrupção explicitamente; desconectar limpa o livro associado ao controller, permitindo reenviar a ação de abertura ao reconectar. Um play remoto sem sessão de leitura válida é pausado, sem autorizar áudio órfão.

## Verificações reproduzíveis

Em `android/`, com JDK 17 e SDK plataforma 36/build-tools 36.0.0:

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug --console=plain
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s <serial> shell am instrument -w -r -e class br.com.voxlibris.PlaybackServiceTest br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner
adb -s <serial> shell am instrument -w -r -e class br.com.voxlibris.NarrationPersistenceTest br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner
```

`NarrationSessionsTest` e `PreparedAudioSessionsTest` verificam regras pelos casos de uso com fronteiras controladas; não comprovam integração Android. `NarrationPersistenceTest` usa Room e arquivos reais para ponto/interrupção/reabertura. `PlaybackServiceTest` usa serviço/controller Media3, Opus e foco reais: continuidade após a atividade parar, notificação, pausa sem retomada por ganho de foco e play explícito por controller. Parar uma atividade não equivale a provar tela bloqueada ou hardware Bluetooth.

Resultados, ambiente, distinção entre evidência herdada e reexecutada e limitações estão em [qa/narration-background-20261027.md](qa/narration-background-20261027.md).

## Roteiro manual — S24 FE Android 16

1. Com recursos/arquivo locais, preparar áudio e iniciar a reprodução. Apagar/bloquear a tela e observar continuidade, notificação, abertura do livro e controles de play/pausa.
2. Parear Bluetooth convencional do carro; testar play/pausa pelo carro e ponto ao voltar à tela, sem Android Auto. Desconectar durante reprodução: deve pausar; reconectar não deve retomar até um play explícito.
3. Receber uma chamada e provocar perda de foco por outro áudio. Conferir pausa e ponto; encerrar chamada/restaurar foco não deve retomar sozinho.
4. Repetir em 1,15×/1,5×/2,0×, atravessando sentenças e capítulos. Conferir destaque ao voltar, ausência de saltos e pausa ao faltar segmento preparado. Registrar ao menos 30 minutos do conjunto final, sem inferir aprovação pela duração de um teste sintético.
5. No imediato, apagar a tela: deve pausar e orientar preparo, sem síntese em segundo plano. Durante preparo, sair da tela e conferir cancelamento com segmentos confirmados preservados.
6. Fechar livro/remover tarefa e conferir ausência de áudio/notificação órfã. Encerrar o processo durante reprodução, reabrir e conferir ponto confirmado e silêncio até ação explícita.

Registrar versão/commit, aparelho/Android, duração, voz, velocidade, saídas usadas, pausas esperadas e falhas. Sem esse registro não há aceite físico, meta de latência, consumo ou fidelidade auditiva comprovados.
