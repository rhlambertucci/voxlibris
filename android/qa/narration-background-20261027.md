# Segundo plano e Bluetooth — #41

Registro iniciado pelo handoff de 27/10 e continuado em **28/10/2026**, em outro computador. O nome do arquivo foi mantido conforme o handoff; os resultados desta continuação são de 28/10. Não representa aceite físico nem Code Review independente final.

## Estado recebido e compatibilidade

- Branch: `feat/41-segundo-plano-bluetooth`; WIP publicado: `a967c3b098ef5039fd8beeff0f92f3f96c85fdac`.
- Base do WIP: `1771dab0b29a1a2848bdca59a074d32a9e4910ff`.
- Master consultada na continuação: `32df02a355c4c05437c7fdf8f91e3a42ad05ddaf` (integração da #42). `git merge-tree --write-tree HEAD origin/master` concluiu sem conflito textual antes e depois das correções. A árvore combinada também passou pela validação descrita abaixo, sem integrar branches.
- Pasta de coordenação sem Git preservada em `C:\Vibe_Coding\VoxLibris`. Repositório em `C:\Vibe_Coding\VoxLibris-repo`; execução no worktree isolado `C:\Vibe_Coding\VoxLibris-issue-41`, inicialmente limpo no WIP solicitado.
- Continuação em commit adicional descendente do WIP, sem amend/rebase, descarte de histórico, PR ou merge. O diff para revisão deve incluir o WIP e a continuação, não apenas o último commit.

### Compatibilidade efetivamente validada com a master

Código da continuação: `91a5cc8`. A simulação contra `32df02a` produziu a árvore `def4814d6611afa06a4bf6a2964a2beca835905d`, exportada por `git archive` para `C:\Android\issue41-compat`, fora dos worktrees. Não se executou `git merge`, não se criou commit de integração e a branch master permaneceu limpa.

Na cópia combinada foi executado `gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain`: **123 testes aprovados, zero falhas/ignorados; lint com zero erros e 23 avisos; ambos os APKs compilados**. O build levou 52 s. Isso cobre compilação, unitários e análise estática da combinação com a #42, não instrumentação nem aceite físico. Relatório local: `C:\Android\issue41-compat.log`.

## Evidências herdadas — não confundir com reexecução

O comentário de handoff da Issue #41 registra APKs compilados, três testes de `NarrationPersistenceTest` aprovados no emulador e os três casos originais de `PlaybackServiceTest` aprovados individualmente. A classe completa ainda não tinha evidência conjunta. Não houve aceite do S24 FE.

## Continuação — verificações locais

Ambiente: Windows, Microsoft OpenJDK 17.0.21, Gradle 9.1.0, plataforma Android 36 e build-tools 36.0.0. `local.properties` aponta somente para o SDK desta máquina e permanece ignorado pelo Git.

| Verificação | Resultado em 28/10/2026 |
|---|---|
| Regressão do imediato: tentar reiniciar após `background()` | Vermelho reproduzido; após correção, não sintetiza nem inicia até voltar ao primeiro plano |
| Regressão preparada: próxima sentença sem apresentação de tela parada | Vermelho reproduzido; após correção, continua sem exigir Readium/WebView em segundo plano |
| `NarrationSessionsTest` + `PreparedAudioSessionsTest` | 20 testes aprovados após as correções |
| `:app:testDebugUnitTest` | 117 testes, zero falhas, zero ignorados |
| `:app:lintDebug` | Zero erros, 22 avisos; aprovado após trocar constantes de erro antigas por `SessionError`, sem baseline/supressão de erros |
| `:app:assembleDebug :app:assembleDebugAndroidTest` | Aprovados com as correções e sem os logs de diagnóstico |
| `PlaybackServiceTest` completa, API 36 | **Bloqueada pelo emulador deste host; não executada nesta continuação** |
| `NarrationPersistenceTest`, API 36 | **Reexecução bloqueada pelo mesmo ambiente; evidência anterior apenas herdada** |
| `.github/scripts/test-pr-scope.sh` | Todos os oito casos aprovados; diff sem caminhos protegidos |
| S24 FE / Bluetooth / carro / chamada real | **Pendente: sem aparelho físico conectado** |

O primeiro lint também detectou escape incorreto no caminho local do SDK, corrigido apenas no arquivo ignorado. As dependências não foram atualizadas para eliminar avisos de versão. APKs e relatórios Gradle são artefatos locais, não arquivos de produção versionados.

### Bloqueio dos instrumentados neste computador

SDK/emulador instalados localmente: Android Emulator 37.2.12, imagem Google APIs API 36 revisão 7 x86_64, AVD exclusivo `VoxLibris_API_36`, 4096 MiB. WHPX foi detectado como disponível. Tentados boot frio sem snapshot, dois núcleos, renderização software/SwiftShader, Vulkan desativado e execução sem aceleração. Os processos QEMU ficaram com as threads suspensas; nas tentativas aceleradas, o log do guest parou durante o boot, perto de 20–22 s. `adb devices` chegou a listar o emulador, mas isso não comprovou prontidão: `adb shell getprop sys.boot_completed` não respondeu no limite de 30 s. Não houve instalação dos APKs nem execução dos testes nesse estado.

A alteração temporária do perfil de atividade do host não resolveu e foi restaurada a `balanced`. Não foi determinada a causa raiz da suspensão. Os processos de emulador iniciados pela tarefa foram encerrados; não se alteraram políticas de segurança/virtualização do Windows. Downloads Java inicialmente parados avançaram com preferência IPv4. Logs locais de diagnóstico: `C:\Android\issue41-*.log`, fora do repositório.

**Pendência objetiva para a próxima bancada:** executar a classe `PlaybackServiceTest` inteira (agora quatro casos: os três herdados e a integração adicional) e os três casos de `NarrationPersistenceTest` num emulador API 36 operacional. Compilar o APK de testes não equivale a aprová-los. A estabilização do teardown e a nova integração ainda precisam dessa evidência conjunta.

## Standards — revisão interna

Zero violações documentais confirmadas; duas preocupações heurísticas no WIP:

1. **Isolamento do teste/serviço:** teardown liberava controllers sem aguardar o serviço e podia sobrepor casos. Corrigido: teste recusa sessão prévia, pausa o controller direto e aguarda encerramento do serviço/notificação antes de remover as fixtures e iniciar outro caso. Uma sessão prévia ignorada não é encerrada pelo teardown.
2. **Possível duplicação de interpretação de interrupções entre serviço e cliente:** mantida como defesa do adaptador para eventos remotos e foco, sem refatoração arquitetural fora das pendências. O sinal explícito de sessão continua sendo a fonte que evita perder a interrupção após nova pausa. Não é violação de padrão documentado nem evidência de falha por si só.

## Spec — revisão interna

1. **Apresentação de EPUB em segundo plano:** o callback ainda podia existir com a atividade parada. Corrigido: casos de uso dispensam apresentação ao sair da tela, o estado do leitor acompanha `onStart`/`onStop`, e a apresentação em curso não transforma a saída da tela em erro. Ao voltar, o destaque acompanha a sentença corrente.
2. **Play remoto no imediato:** podia reiniciar síntese depois de `background()`. Corrigido no caso de uso: uma nova solicitação imediata em segundo plano pausa o player e mantém a orientação de preparo; voltar à tela não reproduz automaticamente.
3. **Integração controller/cursor/persistência:** acrescentado um caso com Room, arquivos, Opus, `NarrationSessions` e serviço/controllers reais, atravessando sentenças em segundo plano e pausa/retomada remotas. PCM sintético não comprova Kokoro, fidelidade auditiva nem o ciclo completo de uma `ReaderActivity` real com Readium; essa validação continua no roteiro físico.

As correções foram conferidas pelo implementador, sem nova rodada delegada. Este preflight não substitui o Code Review independente solicitado pelo usuário. Logs `android.util.Log.d` de diagnóstico foram removidos do serviço após avaliar os achados.

## Aceite físico que permanece aberto

Executar no Galaxy S24 FE Android 16 o [roteiro de segundo plano](../NARRATION-BACKGROUND.md): tela bloqueada, controles/notificação/abertura do livro, Bluetooth e comandos do carro sem Android Auto, desconexão/reconexão, chamada e foco, fim de segmento/preparo, saída durante síntese, remoção da tarefa e morte real do processo. Registrar ao menos 30 minutos do conjunto final, pausas esperadas e falhas, incluindo destaque/ponto ao retornar ao leitor. Sem essa execução não há aprovação física, latência, memória/bateria ou qualidade auditiva presumidas.

## Correções dos bloqueantes do Code Review — 28/10/2026

- Manifesto corrigido para `android:exported="false"` no serviço, em acordo com a documentação. Foi escolhida a alternativa de serviço privado: não se ampliou o escopo para aceitar controllers arbitrários nem se alterou o formato/fonte de áudio empacotado. O manifesto empacotado também foi conferido após o build.
- `resumeFromMediaControls` agora pausa o player quando não existe `state.session`, antes de retornar sem autorizar narração.
- `onTaskRemoved` sinaliza `EXTRA_INTERRUPTED` após pausar. A desconexão do controller atual limpa `activityBookId`, permitindo reenviar a atividade do mesmo livro após reconexão.
- Removido o `stopSelf()` temporizado de 1 s. `ACTION_STOP` para o player e limpa os itens de mídia; starts tardios de notificação sem reprodução são encerrados por `onStartCommand` com `stopSelfResult(startId)`. Um novo play limpa o pedido de parada, sem um callback antigo capaz de abortá-lo.
- O teste instrumentado existente de controller agora também verifica stop seguido de novo play, continuidade e serviço iniciado após 1,5 s. A fixture verifica pelo `PackageManager` que o serviço não é exportado. São asserções adicionais nos quatro casos existentes, não novos testes unitários.

Validação desta correção: `gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain` aprovado em 1 min 2 s. **117 unitários, zero falhas/ignorados; lint com zero erros e 21 avisos; APK do aplicativo e APK de testes compilados.** Antes disso, os 20 unitários focados de narração/preparo e a compilação Kotlin instrumentada também passaram. Log local: `C:\Android\issue41-review-fixes-full.log`.

Os instrumentados modificados foram **compilados, não executados** nesta rodada. Permanecem as limitações do emulador e do aceite físico acima, incluindo a verificação de controles de sistema/Bluetooth com o serviço privado. Sem novo PR, merge ou reescrita do WIP.
